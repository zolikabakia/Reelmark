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
        FIT("fit", "Full screen (the whole frame as large as it fits; sideways the controls beside it)"),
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
     *  each gap, the battery giving way; 3: in the storage card's place, the card hidden, #450), the
     *  buttons' size, and the left button's and the right button's x in the strip (unused in mode 1):
     *  never over the storage card or the histogram. */
    fun barsRoundButtons(vl: Float, sideW: Float, cx: Float, sw: Float, gap: Float, sideRoom: Float, bs: Float, d: Float,
                         metersL: Float = Float.MAX_VALUE): FloatArray {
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
                // one each side of the card, as big as both gaps allow, clear of the meters; with no
                // room for even a small one (a narrow window), mode 3: the two take the storage card's
                // place, which steps aside, so they are never over anything (#426) and still there to
                // reach (1.1.6, #450: they were hidden, the screen lock and hide out of reach)
                val leftRoom = cardL - gapL
                val rightRoom = minOf(gap, metersL - 6 * d - cardR)
                val s = minOf(bs, leftRoom, rightRoom)
                if (s < minS) {
                    val cs = maxOf(0f, minOf(bs, (cardR - cardL - 8 * d) / 2))
                    floatArrayOf(3f, cs, cx - cs - 4 * d, cx + 4 * d)
                } else floatArrayOf(2f, s, gapL + maxOf(0f, (leftRoom - s) / 2), cardR + maxOf(0f, (rightRoom - s) / 2))
            }
        }
    }

    /** Upright with a landscape clip (1.1.4, #432, #425): where the rows go in [top]..[bottom] (under
     *  the timecode row, over the tabs), for a picture at most [pictureMax] tall, the controls
     *  ([controlsH]: the record row, readouts and tools) and the storage card ([storageRoom]).
     *  Returns pictureTop, pictureH, controlsTop, storageTop, panelTop. An open panel ([panelOpen])
     *  lies over the gap and card under the tools: nothing else moves when it opens or closes (a
     *  panel closing at the record press moved the record button mid-take). The spare height is
     *  spread over three gaps of at most [maxGap] (a tablet's would be ~140 dp), what is left
     *  centring the block. 1.4.5 (#583): where the picture would come out under [minPicture], the panel's room
     *  under the tools goes first (popovers lie beside their control since 1.4.0), then the storage card (the sixth
     *  value is 0 then: the card is left out); at 540x1200 the picture had no height at all. Pure; unit-tested. */
    fun uprightRows(top: Float, bottom: Float, pictureMax: Float, controlsH: Float, storageRoom: Float, panelH: Float,
                    panelOpen: Boolean, maxGap: Float, minPicture: Float, d: Float): FloatArray {
        val avail = bottom - top
        // the room under the tools fits the storage card and an open panel, in both states (1.1.6,
        // #448: on a short screen the panel, pulled up by the bottom, covered the tools row); on a
        // short screen the picture gives way
        var under = maxOf(storageRoom, panelH + 6 * d)
        var storage = true
        val want = minOf(minPicture, pictureMax)   // (a picture limited by the width already wants less)
        if (avail - controlsH - under - 4 * d < want) under = storageRoom
        if (avail - controlsH - under - 4 * d < want) {
            under = 0f
            storage = false
        }
        // on a very short screen (or split screen) the picture shrinks, never grows past the room
        // left for the tools and the panel (1.1.8, #462: a fallback that ignored that room grew
        // it, and the panel covered the tools again)
        val pvH = maxOf(0f, minOf(pictureMax, avail - controlsH - under - 4 * d))
        val free = maxOf(0f, avail - pvH - controlsH - under)
        val gap = minOf(free / 3f, maxGap)
        val lead = maxOf(0f, free - 3 * gap) / 2f
        val pictureTop = top + lead + gap
        val controlsTop = pictureTop + pvH + gap
        val storageTop = controlsTop + controlsH + gap
        // the panel under the tools, but never past the bottom
        // (where the panel's room gave way, the popover opens above the tools instead: the panel's top stays under them)
        val panelTop = if (under >= panelH + 6 * d) minOf(controlsTop + controlsH + 6 * d, bottom - panelH) else controlsTop + controlsH + 6 * d
        return floatArrayOf(pictureTop, pvH, controlsTop, storageTop, panelTop, if (storage) 1f else 0f)
    }

    /** A turned view's centre (1.1.4, #434): [c] kept at least [half] of its turned size inside
     *  [min]..[max], so a turned toast never runs off the screen or under the status bar. */
    fun clampCentre(c: Float, half: Float, min: Float, max: Float): Float =
            if (max - min <= 2 * half) (min + max) / 2 else c.coerceIn(min + half, max - half)

    /** The camera screen held sideways (1.2.0, #479): where everything goes. */
    class Landscape(
            /** The readouts, timecode, histogram, meters and storage are a column at the left ([side]),
             *  else a strip above the picture and one below it. */
            val side: Boolean,
            /** The picture box: the largest box of the clip's shape in what the controls leave,
             *  centred (fit, bars); the whole area left of the control column (fill). */
            val pic: FloatArray,
            /** The control column: the record button with the tools above and below it. */
            val ctrl: FloatArray,
            /** The mode tabs: a slim strip of icons at the far edge. */
            val tabs: FloatArray,
            /** The left column, or the strip above the picture. */
            val info: FloatArray,
            /** The strip below the picture (strips only; else empty). */
            val info2: FloatArray)

    /** The left column's backing inside its box, dp (CineActivity.layoutLandSide's infoBack). */
    const val LAND_INSET_DP = 4f

    const val LAND_COL_DP = 76f
    const val LAND_TABS_DP = 52f
    const val LAND_TOP_DP = 46f
    const val LAND_BOTTOM_DP = 52f
    const val LAND_GAP_DP = 8f
    /** The room kept under the picture in the strip layout, for an open panel (1.2.1, #481). */
    const val LAND_STRIP_PANEL_DP = 150f

    /** The left column's width for a content area [width] wide (1.2.0, #479): a sixth of it, at least
     *  150 dp and at most 200 dp. */
    fun landInfoWidth(width: Float, d: Float): Float = (width * 0.18f).coerceIn(150 * d, 200 * d)

    /** The camera screen held sideways (1.2.0, #479: the readouts lay on the picture, the timecode
     *  was large over its top, three cards covered its bottom, two columns at the right took a
     *  quarter of the width and the picture wasn't centred). In the content area [l]..[r] x [t]..[b]
     *  (inside the system bars), for a clip of [ratio] (width / height) and the preview [layout]:
     *  - at the right edge one control column ([LAND_COL_DP] dp: record and tools) and the mode
     *    tabs as a slim icon strip at the far edge ([LAND_TABS_DP] dp);
     *  - the readouts and the rest either in a left column ([landInfoWidth]) or in a strip above the
     *    picture and one below it, whichever leaves the bigger picture (a wide phone: the column; a
     *    16:10 tablet: the strips), "between the bars" too (1.2.1, #481: forced to the strips, a
     *    phone's panel had nowhere to go but the picture); the strips keep room under the picture
     *    for an open panel ([LAND_STRIP_PANEL_DP]);
     *  - fit and bars: the picture is the largest box of the clip's shape in what is left, centred,
     *    with nothing over it and the strips meeting its edges; fill: the picture takes the whole
     *    area left of the control column and the column or strips lie over it (each on a dark backing).
     *  Pure; unit-tested. */
    fun landscapeLayout(layout: PreviewLayout, l: Float, t: Float, r: Float, b: Float, ratio: Float, d: Float): Landscape {
        val gap = LAND_GAP_DP * d
        val tabs = floatArrayOf(r - LAND_TABS_DP * d, t, r, b)
        val ctrl = floatArrayOf(tabs[0] - LAND_COL_DP * d, t, tabs[0], b)
        val areaR = ctrl[0]
        val infoW = landInfoWidth(r - l, d)
        val topH = LAND_TOP_DP * d
        val botH = LAND_BOTTOM_DP * d
        fun fit(x0: Float, y0: Float, x1: Float, y1: Float): FloatArray {
            val aw = maxOf(1f, x1 - x0)
            val ah = maxOf(1f, y1 - y0)
            var w = aw
            var h = w / ratio
            if (h > ah) {
                h = ah
                w = h * ratio
            }
            val x = x0 + (aw - w) / 2
            val y = y0 + (ah - h) / 2
            return floatArrayOf(x, y, x + w, y + h)
        }
        // centred between the columns as they are drawn (1.4.3, #553): the left column's backing sits LAND_INSET_DP
        // inside its box, so 1.4.2's picture had 4 dp more room on its left than on its right
        val sideBox = fit(l + infoW - LAND_INSET_DP * d + gap, t, areaR - gap, b)
        // the strips: the picture right under the top strip, and under it room for an open panel
        // (1.2.1, #481: the panel lay over the picture) as well as the bottom strip's own
        val stripRoom = maxOf(botH, LAND_STRIP_PANEL_DP * d)
        val stripFit = fit(l + gap, t + topH, areaR - gap, b - stripRoom)
        val stripBox = floatArrayOf(stripFit[0], t + topH, stripFit[2], t + topH + (stripFit[3] - stripFit[1]))
        fun area(p: FloatArray) = (p[2] - p[0]) * (p[3] - p[1])
        // whichever leaves the bigger picture, in every preview layout (1.2.1, #481: "between the
        // bars" took the strips on a phone too, and the panel there covered the picture)
        val side = area(sideBox) >= area(stripBox)
        val none = floatArrayOf(0f, 0f, 0f, 0f)
        if (layout == PreviewLayout.FILL) {
            val pic = floatArrayOf(l, t, areaR, b)
            return if (side) Landscape(true, pic, ctrl, tabs, floatArrayOf(l, t, l + infoW, b), none)
            else Landscape(false, pic, ctrl, tabs, floatArrayOf(l, t, areaR, t + topH), floatArrayOf(l, b - botH, areaR, b))
        }
        return if (side) Landscape(true, sideBox, ctrl, tabs, floatArrayOf(l, t, l + infoW, b), none)
        else Landscape(false, stripBox, ctrl, tabs,
                floatArrayOf(stripBox[0], stripBox[1] - topH, stripBox[2], stripBox[1]),
                floatArrayOf(stripBox[0], stripBox[3], stripBox[2], b))
    }

    /** Where an open panel goes sideways (1.2.1, #481): over the left column below the timecode row
     *  ([tcBottom]), inside it; in the strip layout across the room under the picture. Never over
     *  the picture in fit or bars (in fill the column and strips lie over it by design). Pure;
     *  unit-tested. */
    fun landscapePanel(land: Landscape, tcBottom: Float, d: Float): FloatArray {
        val i = land.info
        val b = land.info2
        return if (land.side) floatArrayOf(i[0] + 4 * d, tcBottom + 6 * d, i[2] - 4 * d, i[3] - 4 * d)
        else floatArrayOf(b[0], b[1] + 4 * d, b[2], b[3] - 4 * d)
    }

    /** The focus tool's badge (1.4.3, #556): AF on auto, MF on manual, so manual focus is easy to find. Pure. */
    fun focusBadge(auto: Boolean): String = if (auto) "AF" else "MF"

    /** A readout's label and badge made smaller to fit its cell (1.4.3, #560: at 540x1200 with large text the labels ran
     *  into each other and TINT was cut): the scale for a label [labelW] wide with a badge [badgeW] in [room], at least
     *  [min] (below it the label is shortened with an ellipsis). Pure; unit-tested. */
    fun labelScale(labelW: Float, badgeW: Float, room: Float, min: Float = LABEL_MIN): Float {
        val need = labelW + badgeW
        return if (need <= room || need <= 0f) 1f else (room / need).coerceIn(min, 1f)
    }

    /** The smallest a readout's caption is made (1.4.3, #560). */
    const val LABEL_MIN = 0.55f

    /** One caption scale for a row of readouts (1.4.4, #570): the smallest any of its cells needs ([scales]), so the
     *  captions in one row are one size. Pure; unit-tested. */
    fun rowLabelScale(scales: List<Float>): Float = scales.minOrNull()?.coerceIn(LABEL_MIN, 1f) ?: 1f

    /** Below this caption scale the auto badge's boxed A gives way to a dot (1.4.3, #560). */
    const val BOX_BADGE_MIN = 0.85f

    /** A caption's short form, used where the whole caption won't fit even at [LABEL_MIN] (1.4.3, #560: at 540 px wide
     *  SHUTTER came out as "SH..."). Pure; unit-tested. */
    fun shortLabel(label: String): String = when (label.uppercase(java.util.Locale.US)) {
        "SHUTTER" -> "SHTR"
        else -> label
    }

    /** How many of a label's [n] letters fit with an ellipsis, given each prefix's width [widthOf] (with the ellipsis)
     *  and [room] (1.4.3, #560: below the smallest scale the label is shortened, not cut). All [n] when the whole label
     *  fits; at least 1. Pure; unit-tested. */
    fun labelKeep(n: Int, room: Float, whole: Float, widthOf: (Int) -> Float): Int {
        if (whole <= room) return n
        var k = n - 1
        while (k > 1 && widthOf(k) > room) k--
        return maxOf(1, k)
    }

    /** The text size that fits words [width] wide (at [base]) into [max] (1.2.1, #485): a little under
     *  the exact width, because text measured at the scaled size can come out a fraction of a pixel
     *  wider and was then cut by a letter ("16 MB/mi"); never below [floor], never above [base].
     *  Pure; unit-tested. */
    fun fittingTextSize(base: Float, width: Float, max: Float, floor: Float): Float =
        if (width <= max * FIT_ROOM || width <= 0f) base else minOf(base, maxOf(floor, base * max * FIT_ROOM / width))

    /** The share of a chip's width its words may take (room for rounding and the chip's edge). */
    const val FIT_ROOM = 0.92f

    /** A message's line height and its top and bottom padding together (the toast: 14 sp words,
     *  8 dp above and below). */
    const val TOAST_LINE_DP = 20f
    const val TOAST_PAD_DP = 16f
    /** The slim message (1.3.0, #501): 12 sp words, 4 dp above and below. */
    const val TOAST_SLIM_LINE_DP = 16f
    const val TOAST_SLIM_PAD_DP = 8f

    /** How many lines of a message fit from [top] to [bottom], at least one (it is then cut short). */
    fun toastLines(top: Float, bottom: Float, d: Float): Int =
        maxOf(1, ((bottom - top - TOAST_PAD_DP * d) / (TOAST_LINE_DP * d)).toInt())

    /** Where a message shows sideways (1.2.1, #485): centre x, top, widest width and how many lines it
     *  may take; never on the picture (fit, bars). In the left column under the timecode, or over the
     *  timecode while a panel is open (1.2.2, #487: it lay over the panel's top chips); in the strip
     *  above the picture as many lines as the strip holds (1.2.2, #486: a second line ran onto the
     *  picture). Pure; unit-tested. */
    fun landscapeToast(land: Landscape, tcBottom: Float, d: Float, panelOpen: Boolean = false): FloatArray {
        val i = land.info
        val cx = (i[0] + i[2]) / 2
        val oneLine = (TOAST_PAD_DP + TOAST_LINE_DP) * d
        return if (land.side) {
            if (panelOpen) {
                // 1.3.0 (#501): in the empty band above the picture, as wide as the picture, where it holds a
                // line (the room over the timecode cut a message to ~17 characters); else over the timecode
                // (the band below when the one above is too low: the picture sits high on a phone)
                // a slim message (12 sp words, 4 dp above and below) where the band is too low for the usual one
                val p = land.pic
                val above = p[1] - i[1]
                val below = i[3] - p[3]
                val slim = (TOAST_SLIM_PAD_DP + TOAST_SLIM_LINE_DP) * d
                val band = maxOf(above, below)
                val y0 = if (above >= below) i[1] else p[3]
                if (band >= oneLine + 4 * d) floatArrayOf((p[0] + p[2]) / 2, y0 + (band - oneLine) / 2, p[2] - p[0] - 16 * d, 1f, 0f, 0f)
                else if (band >= slim + 2 * d) floatArrayOf((p[0] + p[2]) / 2, y0 + (band - slim) / 2, p[2] - p[0] - 16 * d, 1f, 0f, 1f)
                else {
                    val top = i[1] + 4 * d
                    floatArrayOf(cx, top, i[2] - i[0] - 16 * d, toastLines(top, tcBottom + 4 * d, d).toFloat(), 0f)
                }
            } else floatArrayOf(cx, tcBottom + 8 * d, i[2] - i[0] - 16 * d, 3f, 0f)
        } else {
            val b = land.info2
            val rowEnd = minOf(b[3], b[1] + LAND_BOTTOM_DP * d)
            if (!panelOpen && b[3] - rowEnd >= oneLine + 8 * d) {
                // 1.3.0 (#504): in the empty room under the bottom strip's row, not over the top strip's readouts
                val top = rowEnd + 4 * d
                floatArrayOf((b[0] + b[2]) / 2, top, (b[2] - b[0]) * 0.6f, toastLines(top, b[3] - 4 * d, d).toFloat(), 0f)
            } else {
                // over the top strip (as many lines as it holds, #486), the readouts faded under it (#504)
                val top = i[1] + 4 * d
                floatArrayOf(cx, top, (i[2] - i[0]) * 0.6f, toastLines(top, i[3] - 2 * d, d).toFloat(), 1f)
            }
        }
    }

    /** A tap on monitoring tool [i] (1.3.0, #497): a tool that is off turns on and shows its settings; one that
     *  is on but whose settings aren't the ones shown ([shown]) shows them and stays on; the one whose settings
     *  are shown turns off. 1.2.x turned an on tool off at any tap, so with several on the person had to turn one
     *  off and on again to reach its settings. [hasOptions]: false colour has none. Returns whether the tool is
     *  on and whose settings are shown (-1: none). Pure; unit-tested. */
    fun toolTap(i: Int, on: Boolean, shown: Int, hasOptions: Boolean): Pair<Boolean, Int> = when {
        !on -> true to (if (hasOptions) i else shown)
        shown != i && hasOptions -> true to i
        else -> false to (if (shown == i) -1 else shown)
    }

    /** Whether a lens's zoom range from [lo] to [hi] is any use (1.3.0, #498): more than one step's worth. Pure. */
    fun zoomUseful(lo: Float, hi: Float): Boolean = hi - lo > 0.05f

    /** What the zoom panel says on a lens that can't zoom (1.3.0, #498). */
    const val NO_ZOOM = "This lens can't zoom"

    /** ... and in slow motion, where Reelmark's crop isn't used (1.3.2, #508). */
    const val NO_ZOOM_SLOWMO = "No zoom on this lens in slow motion"

    // ---- the person's frame (1.2.2, #488, #490, #491) ----

    /** The camera screen is laid out sideways: the screen's own shape, or the other one when the
     *  controls are turned a quarter ([turn] -90, 0, 90 or 180 degrees, clockwise) to the way the
     *  person holds the phone while the screen stays still. Pure; unit-tested. */
    fun personLandscape(screenLandscape: Boolean, turn: Int): Boolean = screenLandscape != (turn % 180 != 0)

    /** The screen's insets (left, top, right, bottom) as the person sees them with the controls
     *  turned by [turn]: turned 90 (their top at the screen's right) the screen's top inset is their
     *  left one. Pure; unit-tested. */
    fun personInsets(l: Float, t: Float, r: Float, b: Float, turn: Int): FloatArray = when (((turn % 360) + 360) % 360) {
        90 -> floatArrayOf(t, r, b, l)
        180 -> floatArrayOf(r, b, l, t)
        270 -> floatArrayOf(b, l, t, r)
        else -> floatArrayOf(l, t, r, b)
    }

    /** Where a point ([x], [y]) of the person's frame lies on the [scrW] x [scrH] screen, the frame
     *  turned [turn] degrees clockwise (as View.rotation turns a view). Pure; unit-tested. */
    fun toScreen(x: Float, y: Float, turn: Int, scrW: Float, scrH: Float): FloatArray = when (((turn % 360) + 360) % 360) {
        90 -> floatArrayOf(scrW - y, x)
        180 -> floatArrayOf(scrW - x, scrH - y)
        270 -> floatArrayOf(y, scrH - x)
        else -> floatArrayOf(x, y)
    }

    /** The upright top bar (1.4.4, #568): the storage chip's width, the round buttons' size, the edge margin and the gap
     *  between parts, for a bar [width] px wide; below [TOP_NARROW_DP] it is [narrow]: the buttons smaller, the chip a
     *  short one (no icon, the time without its seconds), so the timecode between them keeps a readable size (at 540 px
     *  wide the chip read '3:4(' and the timecode was tiny). Pure; unit-tested. */
    class TopRow(val narrow: Boolean, val chip: Float, val button: Float, val edge: Float, val gap: Float)

    fun topRow(width: Float, d: Float): TopRow = if (width < TOP_NARROW_DP * d) TopRow(true, 48 * d, 30 * d, 6 * d, 3 * d)
    else TopRow(false, minOf(116 * d, width * 0.28f), 40 * d, 8 * d, 8 * d)

    const val TOP_NARROW_DP = 300f

    /** The storage chip's words (1.4.4, #568): whether its icon shows and the words' scale, for a chip [w] x [h] whose time
     *  is [textW] wide at full size: the icon goes first, then the words get smaller (to 60 %) so they are never cut.
     *  Pure; unit-tested. */
    fun chipFit(w: Float, h: Float, textW: Float): Pair<Boolean, Float> {
        val pad = h * 0.42f
        val iconRoom = h * 0.6f + h * 0.3f
        if (pad + iconRoom + textW <= w - pad) return true to 1f
        val room = w - 2 * pad
        return false to if (textW <= room || textW <= 0f) 1f else (room / textW).coerceIn(0.6f, 1f)
    }

    /** The time left as the short chip shows it (1.4.4, #568): hours and minutes as '3h46' from an hour up, else mm:ss. */
    fun shortRemaining(sec: Long): String = if (sec >= 3600) String.format(java.util.Locale.US, "%dh%02d", sec / 3600, sec / 60 % 60)
    else String.format(java.util.Locale.US, "%02d:%02d", sec / 60, sec % 60)

    /** The inverse of [toScreen] (1.4.4, #563): where a point ([x], [y]) of the [scrW] x [scrH] screen lies in the person's
     *  frame turned [turn] degrees. Pure; unit-tested. */
    fun toPerson(x: Float, y: Float, turn: Int, scrW: Float, scrH: Float): FloatArray = when (((turn % 360) + 360) % 360) {
        90 -> floatArrayOf(y, scrW - x)
        180 -> floatArrayOf(scrW - x, scrH - y)
        270 -> floatArrayOf(scrH - y, x)
        else -> floatArrayOf(x, y)
    }

    // ---- the upright camera screen (1.2.2, #492, #493) ----

    /** The upright screen's rows, top to bottom, and the picture; each [l, t, r, b]. */
    class Upright(val top: FloatArray, val read: FloatArray, val pic: FloatArray, val panel: FloatArray,
                  val tools: FloatArray, val row: FloatArray)

    const val UP_TOP_DP = 48f      // the timecode, the storage chip and the round buttons
    const val UP_READ_DP = 54f     // the readouts, one row
    const val UP_TOOLS_DP = 50f
    const val UP_ROW_DP = 84f      // the histogram, the record button and the meters
    const val UP_PANEL_DP = 124f
    const val UP_GAP_DP = 6f

    /** The upright camera screen with an upright picture (a 9:16 clip, a photo held upright), in
     *  [l]..[r] x [t]..[b] (above the tabs): like the screen held sideways (#479), nothing lies on
     *  the picture in fit and bars: a top bar (the timecode, the storage chip, the rotate and hide
     *  buttons) and the readouts above it, the tools and the record row below it, the picture the
     *  largest box of its shape ([ratio], width over height) between them, centred, so what is left
     *  is shared out above and below it rather than left as one band (#493). An open panel takes its
     *  room above the tools from the picture, never lying on it. Fill: the picture takes the whole
     *  area and the rows lie over it on dark backings, the panel too. Pure; unit-tested. */
    fun uprightLayout(layout: PreviewLayout, l: Float, t: Float, r: Float, b: Float, ratio: Float, panelOpen: Boolean, d: Float): Upright {
        val g = UP_GAP_DP * d
        val top = floatArrayOf(l, t, r, t + UP_TOP_DP * d)
        val read = floatArrayOf(l, top[3], r, top[3] + UP_READ_DP * d)
        val row = floatArrayOf(l, b - UP_ROW_DP * d, r, b)
        val tools = floatArrayOf(l, row[1] - UP_TOOLS_DP * d, r, row[1])
        val pw = minOf(r - l, 560 * d)   // a panel, not a stretch, on a tablet (#414)
        val cx = (l + r) / 2
        val panel = floatArrayOf(cx - pw / 2, tools[1] - g - UP_PANEL_DP * d, cx + pw / 2, tools[1] - g)
        val pic = if (layout == PreviewLayout.FILL) floatArrayOf(l, t, r, b) else {
            val pt = read[3] + g
            val pb = maxOf(pt + 1f, (if (panelOpen) panel[1] else tools[1]) - g)
            var w = r - l
            var h = w / ratio
            if (h > pb - pt) {
                h = pb - pt
                w = h * ratio
            }
            val y = pt + (pb - pt - h) / 2
            floatArrayOf(cx - w / 2, y, cx + w / 2, y + h)
        }
        return Upright(top, read, pic, panel, tools, row)
    }

    /** The left column's rows (1.2.0, #479), top to bottom in [top]..[bottom]: the timecode (with the
     *  resolution badge), the readouts' grid (4 rows), the histogram, the meters, the storage chip
     *  (with the battery) and the rotate / hide buttons, each of a fixed height, the height left over
     *  in equal gaps of at most 14 dp (what is still left stays at the bottom). Returns top and bottom
     *  of each row in turn (12 numbers). Pure; unit-tested. */
    /** The histogram's least height in the left column sideways (1.3.0, #500; it grows with the room, 1.4.0, #531). */
    const val LAND_HIST_DP = LayoutRules.LAND_HIST_MIN_DP

    fun landscapeInfoRows(top: Float, bottom: Float, d: Float): FloatArray {
        // on a short column (split screen) every row shrinks alike, so none runs off the bottom
        // (1.2.1, #484)
        // (1.4.6, #588: the meters' row 44 dp, from 38, so the strip keeps its dB scale and its labels on a phone)
        val full = floatArrayOf(28f, 152f, LAND_HIST_DP, LAND_METER_DP, 26f, 36f).map { it * d }
        val n = full.size
        var k = minOf(1f, maxOf(0f, bottom - top - (n - 1) * 2 * d) / full.sum())
        // 1.4.5 (#582): a histogram that would come out under 18 dp is left out and its room goes to the other rows (at
        // 1200x540 it was ~10 px high and the meter strip under it too low for its labels)
        val dropHist = full[2] * k < LAND_HIST_DROP_DP * d
        if (dropHist) k = minOf(1f, maxOf(0f, bottom - top - (n - 1) * 2 * d) / (full.sum() - full[2]))
        val heights = full.mapIndexed { i, v -> if (i == 2 && dropHist) 0f else v * k }.toMutableList()
        // 1.4.0 (#531): the gaps take up to 6 dp each, then the histogram grows with the height left, up to
        // LayoutRules.LAND_HIST_MAX_DP, then the gaps share the rest (at most 14 dp). 1.3.0 (#500) kept it 30 dp in a
        // column with plenty of room, about 50 px on the test phone
        val spare = bottom - top - heights.sum()
        val gap0 = (spare / (n - 1)).coerceIn(2 * d, 6 * d)
        if (!dropHist) heights[2] += (spare - gap0 * (n - 1)).coerceIn(0f, (LayoutRules.LAND_HIST_MAX_DP - LAND_HIST_DP) * d)
        val used = heights.sum()
        val gap = ((bottom - top - used) / (n - 1)).coerceIn(2 * d, 14 * d)
        val out = FloatArray(heights.size * 2)
        var y = top
        for ((i, h) in heights.withIndex()) {
            out[i * 2] = y
            out[i * 2 + 1] = y + h
            y += h + gap
        }
        return out
    }

    /** Below this the sideways column's histogram is left out (1.4.5, #582; renamed in 1.4.6, #590: it shared its name
     *  with LayoutRules.LAND_HIST_MIN_DP, the histogram's least height when shown). */
    const val LAND_HIST_DROP_DP = 18f

    /** The sideways column's meters row (1.4.6, #588). */
    const val LAND_METER_DP = 44f

    /** The level meter's strip across a box [h] px tall (1.4.5, #582): its padding, each bar's height, and whether the
     *  channel labels and the dB scale fit (1 / 0). The scale shows from 36 dp (in a [METER_SCALE_DP] band), the labels
     *  where a bar is at least 7 dp (1.4.6, #588; 1.4.5 had 40 dp and 9 dp); below that they are left out rather than drawn
     *  over each other. Returns pad, bar, labels, scale. Pure; unit-tested. */
    fun meterAcross(h: Float, d: Float): FloatArray {
        // (1.4.6, #588: the scale from 36 dp in a 14 dp band, the labels where a bar is 7 dp; at 40 dp the phone's 38 dp
        // strip had lost its scale)
        val pad = minOf(5 * d, h * 0.12f)
        val scale = h >= 36 * d
        val scaleH = if (scale) METER_SCALE_DP * d else 0f
        val bar = maxOf(1f, (h - pad * 2 - scaleH - 3 * d) / 2f)
        val labels = bar >= 7 * d
        return floatArrayOf(pad, bar, if (labels) 1f else 0f, if (scale) 1f else 0f)
    }

    /** The meter strip's dB scale band (1.4.6, #588). */
    const val METER_SCALE_DP = 14f

    /** The box (left, top, right, bottom) of the [k]th shown cell of [count] in a grid of [cols]
     *  columns filling [w] x [h], row by row (1.2.0, #479: the readouts as a grid in the left column).
     *  Pure; unit-tested. */
    fun gridCell(k: Int, count: Int, cols: Int, w: Float, h: Float): FloatArray {
        val c = maxOf(1, cols)
        val rows = maxOf(1, (count + c - 1) / c)
        val cw = w / c
        val ch = h / rows
        val col = k % c
        val row = k / c
        return floatArrayOf(col * cw, row * ch, (col + 1) * cw, (row + 1) * ch)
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
