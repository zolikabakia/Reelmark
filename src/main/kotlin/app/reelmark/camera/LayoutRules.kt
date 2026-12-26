package app.reelmark.camera

/** The 1.4.0 layout's rules (docs/LAYOUT.md): one even safe area, the picture first and kept where it is when only the
 *  controls turn, popovers beside the control that opened them, sized to what they hold. Pure; unit-tested. */
object LayoutRules {
    /** The share of a rounded screen corner's radius a box's corner keeps clear along both edges, so the box stays
     *  inside the arc: 1 - 1/sqrt(2) = 0.293, with a little room. */
    const val CORNER_SHARE = 0.3f

    /** The base margin of the camera screen's safe area, dp (the 4 dp grid's 8). */
    const val BASE_MARGIN_DP = 8f

    /** The margins (left, top, right, bottom, px) of the camera screen's safe area (1.4.0, #528, #529): each side clear
     *  of the display cutout's inset on it ([cut]: left, top, right, bottom) and of the rounded corners at its two ends
     *  ([radii]: top-left, top-right, bottom-right, bottom-left; 0 for a square corner), at least [base]; then made even,
     *  the left as the right and the top as the bottom, so the controls sit symmetrically in every orientation. 1.3.x
     *  kept the gesture bar's 75 px below the left column and 10 px above it, and let the corners cut the panel on the
     *  side without the cutout. */
    fun safeMargins(cut: FloatArray, radii: FloatArray, base: Float): FloatArray {
        val c = FloatArray(4) { radii.getOrElse(it) { 0f } * CORNER_SHARE }
        val l = maxOf(base, cut.getOrElse(0) { 0f }, c[0], c[3])
        val t = maxOf(base, cut.getOrElse(1) { 0f }, c[0], c[1])
        val r = maxOf(base, cut.getOrElse(2) { 0f }, c[1], c[2])
        val b = maxOf(base, cut.getOrElse(3) { 0f }, c[2], c[3])
        val x = maxOf(l, r)
        val y = maxOf(t, b)
        return floatArrayOf(x, y, x, y)
    }

    /** Whether the picture stands upright on the screen (1.4.0, #537): the frame's own shape ([frameVertical]) turned by
     *  the controls' turn ([turn], -90, 0, 90 or 180): a landscape clip shown with the controls turned a quarter stands
     *  upright on the screen, like an upright clip unturned. */
    fun uprightOnScreen(frameVertical: Boolean, turn: Int): Boolean = frameVertical != (turn % 180 != 0)

    /** The picture's box on the [sw] x [sh] screen with margins [m] (left, top, right, bottom) as the screen's own,
     *  unturned layout places a picture of the frame's shape on the screen (1.4.0, #537): the frame upright
     *  ([frameVertical]) or not, turned by the controls' [turn], [ratio] long side over short. The camera screen uses it
     *  for the picture while the controls are turned, so the picture keeps its size and place through a turn. */
    fun screenPicture(layout: ControlRules.PreviewLayout, sw: Float, sh: Float, m: FloatArray, frameVertical: Boolean, turn: Int,
                      ratio: Float, d: Float, leftHanded: Boolean): FloatArray {
        val left = m[0]
        val top = m[1]
        val right = sw - m[2]
        val bottom = sh - m[3]
        val upright = uprightOnScreen(frameVertical, turn)
        if (sw >= sh) {
            val p = ControlRules.landscapeLayout(layout, left, top, right, bottom, if (upright) 1f / ratio else ratio, d).pic
            return if (leftHanded) floatArrayOf(sw - p[2], p[1], sw - p[0], p[3]) else p
        }
        val contentBottom = bottom - UP_TABS_DP * d
        if (upright) return ControlRules.uprightLayout(layout, left, top, right, contentBottom, 1f / ratio, false, d).pic
        return uprightLandscapePicture(layout, left, top, right, contentBottom, ratio, d)
    }

    // ---- upright with a landscape picture: one source for the camera screen and screenPicture (1.4.1, #545) ----

    /** The upright camera screen's tab bar, dp. */
    const val UP_TABS_DP = 64f
    /** Its timecode row, the record row (histogram, record, meters), the readouts, the tools, the room kept for an open
     *  panel and the storage card, dp. */
    const val UP_TC_DP = 60f
    const val UP_STATUS_DP = 84f
    const val UP_READ_ROW_DP = 58f
    const val UP_TOOL_ROW_DP = 52f
    const val UP_PANEL_ROOM_DP = 124f
    const val UP_STORAGE_DP = 58f

    /** The rows of the upright screen with a landscape picture under the timecode row from [top] down to [contentBottom]
     *  (above the tabs), [left]..[right] wide, for a picture [ratio] long over short: picture top, its height, the
     *  controls' top, the storage card's top, the panel's top (ControlRules.uprightRows). The camera screen lays itself
     *  out from these, and screenPicture keeps the picture there while the controls turn. */
    fun uprightLandscapeRows(top: Float, contentBottom: Float, left: Float, right: Float, ratio: Float, panelOpen: Boolean, d: Float): FloatArray =
            ControlRules.uprightRows(top + UP_TC_DP * d, contentBottom, (right - left) / ratio,
                    (UP_STATUS_DP + UP_READ_ROW_DP + UP_TOOL_ROW_DP) * d, (UP_STORAGE_DP + 12f) * d, UP_PANEL_ROOM_DP * d, panelOpen,
                    48 * d, 120 * d, d)

    /** The picture's box upright with a landscape picture, from [uprightLandscapeRows]. */
    fun uprightLandscapePicture(layout: ControlRules.PreviewLayout, left: Float, top: Float, right: Float, contentBottom: Float,
                                ratio: Float, d: Float): FloatArray {
        val rows = uprightLandscapeRows(top, contentBottom, left, right, ratio, false, d)
        val fill = layout == ControlRules.PreviewLayout.FILL
        return ControlRules.previewBox(layout, left, if (fill) top else rows[0], right, if (fill) contentBottom else rows[0] + rows[1],
                ratio, rows[0], rows[0] + rows[1], topAligned = true)
    }

    // ---- the clock and battery pill (1.4.1, #538) ----

    /** The pill's width, lines and text scale for its words ([oneLine] wide on one line, the clock [clockW] and the battery
     *  [battW] wide when stacked, all at the pill's own text size) with [pad] of padding in [room] (1.4.1, #538: upright it
     *  sat in a fixed 64 dp box on one line and lost the battery): one line when it fits; else the battery under the clock;
     *  else stacked and the words made smaller to fit, down to [MIN_PILL_SCALE] (1.4.2, #549: 1.4.1's note said so but
     *  nothing shrank them, and a narrow room cut them with an ellipsis). Only below that are they cut, with an ellipsis.
     *  Returns width, lines, scale. */
    fun pillFit(oneLine: Float, clockW: Float, battW: Float, pad: Float, room: Float): Triple<Float, Int, Float> {
        if (oneLine + pad <= room) return Triple(oneLine + pad, 1, 1f)
        val widest = maxOf(clockW, battW)
        if (widest + pad <= room) return Triple(widest + pad, 2, 1f)
        val scale = if (widest > 0f) ((room - pad) / widest).coerceIn(MIN_PILL_SCALE, 1f) else 1f
        return Triple(minOf(widest * scale + pad, room), 2, scale)
    }

    /** The zoom pill's size (px) for words [textW] wide at [textPx] (1.4.4, #563): 14 dp either side of the words, and at
     *  least 40 dp tall (the words and 10 dp above and below). Returns width, height. Pure; unit-tested. */
    fun zoomPillSize(textW: Float, textPx: Float, d: Float): FloatArray =
            floatArrayOf(textW + 28 * d, maxOf(40 * d, textPx * 1.2f + 20 * d))

    /** Where the zoom pill's centre goes over the picture [pic] (left, top, right, bottom, in the person's frame): above
     *  its middle by 22 % of its shorter side, clear of the level line through the middle. Pure; unit-tested. */
    fun zoomPillCentre(pic: FloatArray): FloatArray {
        val w = pic[2] - pic[0]
        val h = pic[3] - pic[1]
        return floatArrayOf(pic[0] + w / 2, pic[1] + h / 2 - minOf(w, h) * 0.22f)
    }

    /** The smallest the pill's words are made to fit (1.4.2, #549): 70 % of their size. */
    const val MIN_PILL_SCALE = 0.7f

    // ---- popovers (1.4.1, #539, #543) ----

    /** The free bands beside the picture [pic] inside [safe], between the columns' edges [left] and [right] and, where
     *  strips lie above and below the picture, between [top] and [bottom] (1.4.3, #553): left of it, right of it, above
     *  it and below it (left, top, right, bottom each). */
    fun freeBands(pic: FloatArray, safe: FloatArray, left: Float, right: Float, top: Float = safe[1], bottom: Float = safe[3]): List<FloatArray> {
        val t = maxOf(top, safe[1])
        val b = minOf(bottom, safe[3])
        return listOf(
                floatArrayOf(left, t, pic[0], b),
                floatArrayOf(pic[2], t, right, b),
                floatArrayOf(maxOf(left, pic[0]), t, minOf(right, pic[2]), pic[1]),
                floatArrayOf(maxOf(left, pic[0]), pic[3], minOf(right, pic[2]), b))
    }

    /** Whether boxes [a] and [b] (left, top, right, bottom) overlap. Pure. */
    fun overlaps(a: FloatArray, b: FloatArray): Boolean = a[0] < b[2] && a[2] > b[0] && a[1] < b[3] && a[3] > b[1]

    /** The popover [r0] (placed beside its opener [anchor]) moved into a free band beside the picture [pic] where one holds
     *  it, the band nearest the opener, centred on the opener along the band and kept inside it; else [r0], over the
     *  picture, as before (1.4.3, #553: popovers lay over the picture while there was room beside it). Pure; unit-tested. */
    fun popoverInBand(r0: FloatArray, anchor: FloatArray, pic: FloatArray, bands: List<FloatArray>, gap: Float): FloatArray {
        if (!overlaps(r0, pic)) return r0
        val w = r0[2] - r0[0]
        val h = r0[3] - r0[1]
        val ax = (anchor[0] + anchor[2]) / 2
        val ay = (anchor[1] + anchor[3]) / 2
        var best: FloatArray? = null
        var bestD = Float.MAX_VALUE
        for (b in bands) {
            if (b[2] - b[0] < w + 2 * gap || b[3] - b[1] < h + 2 * gap) continue
            val l = (ax - w / 2).coerceIn(b[0] + gap, b[2] - gap - w)
            val t = (ay - h / 2).coerceIn(b[1] + gap, b[3] - gap - h)
            val dx = l + w / 2 - ax
            val dy = t + h / 2 - ay
            val dd = dx * dx + dy * dy
            if (dd < bestD) {
                bestD = dd
                best = floatArrayOf(l, t, l + w, t + h)
            }
        }
        return best ?: r0
    }

    /** A column popover [r0] that would cover the picture and that no free band holds, moved over the left readout
     *  column's [room] (left, top, right, bottom: from the safe area's edge to just short of the picture), narrowed to the
     *  room where it is wider, centred on its opener [anchor] down the column and kept inside it (1.4.4, #561: on 16:9 and
     *  2.39 frames the bands beside the picture are 21 px wide, so every popover lay over the picture). Null when the
     *  room is narrower than [minW]. Pure; unit-tested. */
    fun popoverOverColumn(r0: FloatArray, anchor: FloatArray, room: FloatArray, minW: Float): FloatArray? {
        val rw = room[2] - room[0]
        val rh = room[3] - room[1]
        if (rw < minW || rh <= 0f) return null
        val w = minOf(r0[2] - r0[0], rw)
        val h = minOf(r0[3] - r0[1], rh)
        val l = room[2] - w   // against the picture's side of the room, the readouts' edge showing past it where it is narrow
        val t = ((anchor[1] + anchor[3]) / 2 - h / 2).coerceIn(room[1], room[3] - h)
        return floatArrayOf(l, t, l + w, t + h)
    }

    /** The sideways tab strip at the far edge (1.4.4, #567): the clock and battery pill [pillW] x [pillH] (0: none) at its
     *  top, centred in the strip [stripL]..[stripR] from [top] + 4 dp, and the mode tabs under it to [bottom]; in Photo
     *  ([photo]) the four tabs a tight group of [PHOTO_TAB_DP] each centred on the shutter at [midY] (1.4.4, #562: at
     *  76 dp they left an empty band beside the shutter). Returns the pill's rect (left, top, right, bottom; empty when
     *  none) and the tabs'. Pure; unit-tested. */
    fun sidewaysStrip(stripL: Float, stripR: Float, top: Float, bottom: Float, pillW: Float, pillH: Float, photo: Boolean, midY: Float,
                      d: Float): Pair<FloatArray, FloatArray> {
        val cx = (stripL + stripR) / 2
        val pill = if (pillW > 0f && pillH > 0f) floatArrayOf(cx - pillW / 2, top + 4 * d, cx + pillW / 2, top + 4 * d + pillH)
        else floatArrayOf(0f, 0f, 0f, 0f)
        val tabsTop = (if (pillH > 0f) pill[3] else top) + 4 * d
        val tabs = if (photo) {
            val g = tabGroup(midY, 4, PHOTO_TAB_DP * d, tabsTop, bottom)
            floatArrayOf(stripL, g[0], stripR, g[1])
        } else floatArrayOf(stripL, tabsTop, stripR, bottom)
        return pill to tabs
    }

    /** The room over the left readout column for a popover (1.4.4, #561; 1.4.5, #577): from the safe area's left edge to
     *  6 dp short of the picture's left edge [picLeft], and from the safe top to 6 dp above the rotate and hide buttons at
     *  the column's foot ([buttonsTop]; 1.4.4 ran to the safe bottom, and a tall popover lay over them). Where the picture
     *  reaches under the column itself (the controls turned by Reelmark, some ways round: 1.4.6, #586), the room runs to
     *  the column's own right edge [columnRight]: a popover there covers only what the column already covers. Pure;
     *  unit-tested. */
    fun columnRoom(safe: FloatArray, picLeft: Float, buttonsTop: Float, d: Float, columnRight: Float = 0f): FloatArray =
            floatArrayOf(safe[0], safe[1], maxOf(picLeft - 6 * d, columnRight), minOf(safe[3], buttonsTop - 6 * d))

    /** A popover's backing alpha (0-255, 1.4.5, #576): opaque over the readout column, where the readouts' values showed
     *  through the nearly opaque backing; nearly opaque elsewhere (1.4.1, #539). Pure; unit-tested. */
    fun popoverAlpha(overColumn: Boolean): Int = if (overColumn) 0xFF else 0xF2

    /** The popover's backing alpha from where it was placed (1.4.6, #587): opaque when it was moved over the readout
     *  column, that is [placed] differs from where it would have gone ([beside]) and lies inside the column's [room];
     *  else nearly opaque ([popoverAlpha]). Pure; unit-tested. */
    fun popoverBackingAlpha(placed: FloatArray, beside: FloatArray, room: FloatArray?): Int =
            popoverAlpha(room != null && !placed.contentEquals(beside) && placed[0] >= room[0] - 0.5f && placed[2] <= room[2] + 0.5f &&
                    placed[1] >= room[1] - 0.5f && placed[3] <= room[3] + 0.5f)

    /** The upright top bar with a landscape clip (1.4.5, #583; 1.4.6, #589): the storage chip (when [chip], the card left
     *  out on a short screen), the timecode, and the rotate and hide buttons, for [left]..[right] from [top] (rects: left,
     *  top, right, bottom; the chip empty when not shown). With the chip the timecode starts after it, as in the vertical
     *  clip's top bar (1.4.5's symmetric margins let a wide chip run under the timecode and left it small); without, it is
     *  centred between margins as wide as the buttons. Pure; unit-tested. */
    class TopBar(val chip: FloatArray, val timecode: FloatArray, val rotate: FloatArray, val hide: FloatArray)

    fun uprightLandscapeTop(left: Float, right: Float, top: Float, chip: Boolean, d: Float): TopBar {
        val tb = ControlRules.topRow(right - left, d)
        val bs = tb.button
        val by = top + 10 * d + bs / 2
        val tcH = UP_TC_DP * d
        val tcR = right - tb.edge - 2 * tb.gap - 2 * bs
        val margin = tb.edge + 2 * tb.gap + 2 * bs
        val chipR = if (chip) floatArrayOf(left + tb.edge, by - 13 * d, left + tb.edge + tb.chip, by + 13 * d) else floatArrayOf(0f, 0f, 0f, 0f)
        val tc = if (chip) floatArrayOf(chipR[2] + tb.gap, top, tcR, top + tcH) else floatArrayOf(left + margin, top, right - margin, top + tcH)
        return TopBar(chipR, tc,
                floatArrayOf(right - tb.edge - tb.gap - 2 * bs, top + 10 * d, right - tb.edge - tb.gap - bs, top + 10 * d + bs),
                floatArrayOf(right - tb.edge - bs, top + 10 * d, right - tb.edge, top + 10 * d + bs))
    }

    /** A box (left, top, right, bottom) on the [scrW] x [scrH] screen as the person's frame turned [turn] degrees sees it
     *  (1.4.5, #578: the turned layouts' picture, for the popovers' bands and room; 1.4.4 did this for the zoom pill).
     *  Pure; unit-tested. */
    fun personBox(box: FloatArray, turn: Int, scrW: Float, scrH: Float): FloatArray {
        val a = ControlRules.toPerson(box[0], box[1], turn, scrW, scrH)
        val b = ControlRules.toPerson(box[2], box[3], turn, scrW, scrH)
        return floatArrayOf(minOf(a[0], b[0]), minOf(a[1], b[1]), maxOf(a[0], b[0]), maxOf(a[1], b[1]))
    }

    /** [box] in the layout's unmirrored frame (1.4.6, #586): left-handed the layout is mirrored about [mirrorW] as it is
     *  placed, so a box read off the screen is mirrored back; [mirrorW] 0: as it is. Pure; unit-tested. */
    fun unmirror(box: FloatArray, mirrorW: Float): FloatArray =
            if (mirrorW <= 0f) box else floatArrayOf(mirrorW - box[2], box[1], mirrorW - box[0], box[3])

    /** The clock pill's words' size (px, 1.4.4, #569; 1.4.5, #581): 12 dp at the screen's [density], whatever the system's
     *  [fontScale] (at 2.0 the sp-sized pill grew wider than a narrow picture); it is fitted to its room after. Pure;
     *  unit-tested. */
    @Suppress("UNUSED_PARAMETER")
    fun pillTextPx(density: Float, fontScale: Float): Float = PILL_TEXT_DP * density

    const val PILL_TEXT_DP = 12f

    /** The upright clock pill's room (1.4.4, #569; 1.4.5, #581): the picture's width [picL]..[picR] less 8 dp (1.4.3 gave it
     *  the screen's width). Pure; unit-tested. */
    fun uprightPillRoom(picL: Float, picR: Float, d: Float): Float = picR - picL - 8 * d

    /** A Photo mode tab's height sideways (1.4.4, #562). */
    const val PHOTO_TAB_DP = 58f

    /** The mode tabs sideways in Photo (1.4.3, #554): a compact group of [n] tabs [slot] tall each, centred on the shutter
     *  at [midY] and kept within [top]..[bottom] (in Video they spread over the column, the pause button between them);
     *  returns top, bottom. Pure; unit-tested. */
    fun tabGroup(midY: Float, n: Int, slot: Float, top: Float, bottom: Float): FloatArray {
        val h = minOf(n * slot, bottom - top)
        val t = (midY - h / 2).coerceIn(top, bottom - h)
        return floatArrayOf(t, t + h)
    }

    /** [r] moved clear of [obstacle] (left, top, right, bottom; null: none) inside [safe], [gap] from it (1.4.1, #539: the
     *  clock pill lay over the frame-rate popover's corner): below it or above it, whichever moves it less and fits;
     *  null when they overlap and neither fits (the obstacle then steps aside). */
    fun clearOf(r: FloatArray, obstacle: FloatArray?, safe: FloatArray, gap: Float): FloatArray? {
        val o = obstacle ?: return r
        val overlap = r[0] < o[2] && r[2] > o[0] && r[1] < o[3] && r[3] > o[1]
        if (!overlap) return r
        val h = r[3] - r[1]
        val below = o[3] + gap
        val above = o[1] - gap - h
        val canBelow = below + h <= safe[3]
        val canAbove = above >= safe[1]
        val t = when {
            canBelow && canAbove -> if (below - r[1] <= r[1] - above) below else above
            canBelow -> below
            canAbove -> above
            else -> return null
        }
        return floatArrayOf(r[0], t, r[2], t + h)
    }

    /** Whether the open popover is a column (1.4.1, #543: worked out before the layout, not inside it): sideways in the
     *  left column's layout always ([side]), in the strips' layout when a tool opened it (beside the tools' rail); upright
     *  a strip. */
    fun popoverColumn(personLandscape: Boolean, side: Boolean, fromCell: Boolean): Boolean = personLandscape && (side || !fromCell)

    /** A column popover's ruler length (dp) for [values] steps (1.4.1, #539): 40 dp a step, at least 160 and at most
     *  [RULER_LEN_DP], so a ruler of a few frame rates is short. */
    fun rulerLength(values: Int): Float = (values * 40f).coerceIn(160f, RULER_LEN_DP)

    /** Where a popover [w] x [h] goes (1.4.0, #535): beside the control that opened it ([anchor]: left, top, right,
     *  bottom), on its [side] (RIGHT of it, LEFT of it, ABOVE it, BELOW it), [gap] from it, centred on it along that
     *  side and moved only as far as it must to stay inside [safe]; never larger than [safe]. Returns left, top, right,
     *  bottom. 1.3.x opened a panel the width of the column or the screen, covering the readouts it belonged to. */
    fun popover(anchor: FloatArray, w: Float, h: Float, safe: FloatArray, side: Side, gap: Float): FloatArray {
        val sw = safe[2] - safe[0]
        val sh = safe[3] - safe[1]
        val pw = minOf(w, sw)
        val ph = minOf(h, sh)
        val cx = (anchor[0] + anchor[2]) / 2
        val cy = (anchor[1] + anchor[3]) / 2
        var l: Float
        var t: Float
        when (side) {
            Side.RIGHT -> { l = anchor[2] + gap; t = cy - ph / 2 }
            Side.LEFT -> { l = anchor[0] - gap - pw; t = cy - ph / 2 }
            Side.ABOVE -> { l = cx - pw / 2; t = anchor[1] - gap - ph }
            Side.BELOW -> { l = cx - pw / 2; t = anchor[3] + gap }
        }
        l = l.coerceIn(safe[0], safe[2] - pw)
        t = t.coerceIn(safe[1], safe[3] - ph)
        return floatArrayOf(l, t, l + pw, t + ph)
    }

    enum class Side { RIGHT, LEFT, ABOVE, BELOW }

    /** A popover's size (dp) for what it holds (1.4.0, #535): sideways a column (a vertical ruler [rulerDp] wide when
     *  there is one, then a column of chips [chipColDp] wide for each row of chips, the AUTO and lock keys on top);
     *  upright a strip (the ruler [rulerDp] tall across at least [rulerLenDp], each row of chips [chipRowDp] tall and as
     *  wide as its [chips], the keys at the right). Returns width, height. */
    fun popoverSize(column: Boolean, hasRuler: Boolean, rows: Int, chips: Int, keys: Boolean, avail: Float, rulerValues: Int = 100): FloatArray {
        val pad = 8f
        return if (column) {
            val w = (if (hasRuler) RULER_DP else 0f) + rows * CHIP_COL_DP + 2 * pad
            val h = (if (keys) KEYS_DP else 0f) + maxOf(if (hasRuler) rulerLength(rulerValues) else 0f, chips * CHIP_ROW_DP) + 2 * pad
            floatArrayOf(maxOf(w, if (keys) KEYS_W_DP else 0f), minOf(h, avail))
        } else {
            val w = maxOf(if (hasRuler) RULER_LEN_DP else 0f, chips * CHIP_W_DP) + (if (keys) KEYS_W_DP else 0f) + 2 * pad
            val h = (if (hasRuler) RULER_DP else 0f) + rows * CHIP_ROW_DP + 2 * pad
            floatArrayOf(minOf(w, avail), h)
        }
    }

    const val RULER_DP = 66f
    const val RULER_LEN_DP = 300f
    const val CHIP_COL_DP = 84f
    const val CHIP_ROW_DP = 40f   // 44 in 1.4.0; 40 keeps the frame-rate popover compact (1.4.1, #539)
    const val CHIP_W_DP = 78f
    const val KEYS_DP = 44f
    const val KEYS_W_DP = 62f

    /** The clock and battery pill (1.4.0, #527): "15:21  82%", with a bolt while charging; the battery left out when it
     *  can't be read. */
    fun statusLine(clock: String, pct: Int, charging: Boolean): String =
            clock.replace(' ', '\u00A0') + (if (pct >= 0) "  $pct%" else "") + (if (charging) "\u00A0\u26A1\uFE0E" else "")

    // ---- the level line (1.4.0, #532) ----

    /** The level line's colours, by key. */
    val LEVEL_COLOURS = linkedMapOf(
            "white" to ("White" to 0xFFFFFFFF.toInt()),
            "amber" to ("Amber" to 0xFFFFB43A.toInt()),
            "green" to ("Green" to 0xFF3BE877.toInt()),
            "red" to ("Red" to 0xFFFF4D4D.toInt()),
            "cyan" to ("Cyan" to 0xFF4FE3F0.toInt()),
            "magenta" to ("Magenta" to 0xFFFF5CF0.toInt()))

    /** The level line's strengths: key, title, the line's width and its dark outline's width on each side (dp). */
    val LEVEL_WEIGHTS = listOf(
            Triple("thin", "Thin", 2.5f to 1.2f),
            Triple("normal", "Normal", 3.5f to 1.5f),
            Triple("bold", "Bold", 5f to 2f))

    /** The level line's look (1.4.0, #532): its colour ([colourKey]; at level, [accent], or green when the line is
     *  already the accent's colour), its width and its dark outline's width on each side (dp) for [weightKey]. 1.3.x
     *  drew a 2 dp white or amber line that was lost over a bright picture. Returns colour, width, outline. */
    fun levelLook(colourKey: String, weightKey: String, level: Boolean, accent: Int): Triple<Int, Float, Float> {
        val c = LEVEL_COLOURS[colourKey]?.second ?: LEVEL_COLOURS.getValue("white").second
        val (w, o) = (LEVEL_WEIGHTS.firstOrNull { it.first == weightKey } ?: LEVEL_WEIGHTS[1]).third
        val col = if (!level) c else if (c == accent) 0xFF3BE877.toInt() else accent
        return Triple(col, w, o)
    }

    // ---- the histogram sideways (1.4.0, #531) ----

    /** The histogram's height in the left column sideways: at least [LAND_HIST_MIN_DP], growing with the column's
     *  spare height up to [LAND_HIST_MAX_DP]. */
    const val LAND_HIST_MIN_DP = 30f
    const val LAND_HIST_MAX_DP = 110f
}
