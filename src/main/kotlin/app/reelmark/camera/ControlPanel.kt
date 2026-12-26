package app.reelmark.camera

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import app.reelmark.camera.ui.Hud
import app.reelmark.camera.ui.Icons
import app.reelmark.camera.ui.RulerView
import net.sourceforge.opencamera.cameracontroller.CameraController
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** The area under the readouts that opens for whichever readout or tool was tapped:
 *  a row of options (chips) on top and a tick ruler below, with LOCK and AUTO keys on the right.
 *  Every range is clamped to the lens in use and, for the shutter, to the frame rate.
 */
internal class ControlPanel(private val a: CineActivity) : RulerView.Listener {
    private enum class Mode(val cell: Int = -1, val tool: Int = -1) {
        NONE, LENS(cell = CineActivity.C_LENS), FPS(cell = CineActivity.C_FPS), SHUTTER(cell = CineActivity.C_SHUTTER),
        IRIS(cell = CineActivity.C_IRIS), ISO(cell = CineActivity.C_ISO), WB(cell = CineActivity.C_WB),
        TINT(cell = CineActivity.C_TINT), ZOOM(tool = CineActivity.T_ZOOM), STAB(tool = CineActivity.T_STAB),
        EV(tool = CineActivity.T_EV), FOCUS(tool = CineActivity.T_FOCUS), TOOLS(tool = CineActivity.T_TOOLS),
        LUT(tool = CineActivity.T_LUT),
        // the Photo mode's (#273)
        DRIVE(tool = CineActivity.T_DRIVE), FORMAT(tool = CineActivity.T_FORMAT), TIMER(tool = CineActivity.T_TIMER)
    }

    /** The LUT panel's list (ids), and the stabilisation chips shown (their meaning). */
    private var lutIds = emptyList<String>()
    private var stabChips = emptyList<String>()

    private val box = Box(a)
    private val chips = Hud.ChipRow(a)
    private val sub = Hud.ChipRow(a)       // tool options (second row for monitoring tools)
    private val ruler = RulerView(a)

    /** The ruler, for the accessibility test hook (#242). */
    internal fun rulerForTest(): RulerView = ruler
    private val lock = SideKey(a, Icons.LOCK, null)
    private val auto = SideKey(a, 0, "AUTO")
    private var mode = Mode.NONE
    private var landscape = false
    var isDragging = false
        private set
    private var subTool = -1               // which monitoring tool's options are shown

    // values behind the ruler and the chips for the current mode
    private var rulerLongs = LongArray(0)
    private var rulerInts = IntArray(0)
    private var rulerFloats = FloatArray(0)
    private val lensChips = ArrayList<LensCatalog.Lens>()
    private var chipInts = IntArray(0)

    init {
        ruler.setListener(this)
        box.addView(chips)
        box.addView(sub)
        box.addView(ruler)
        box.addView(lock)
        box.addView(auto)
        chips.setOnItem { _, i -> onChip(i) }
        sub.setOnItem { _, i -> onSubChip(i) }
        lock.setOnClickListener { onLock() }
        auto.setOnClickListener { onAuto() }
        box.visibility = View.INVISIBLE
    }

    fun view(): View = box

    /** Landscape: the panel is a column along the picture's right edge with a vertical ruler
     *  (as the original does); portrait: a strip under the tool row with a horizontal ruler. */
    private var formSet = false

    /** The popover is a column now (else a strip). */
    val isColumn get() = landscape

    fun setLandscape(l: Boolean) {
        if (formSet && l == landscape) return   // called at every layout sideways (#481)
        // a change of form asks for a layout: never from inside one (1.4.1, #543)
        if (net.sourceforge.opencamera.BuildConfig.DEBUG && a.layingOut)
            android.util.Log.w("Reelmark", "popover (#543): the panel's form changed inside a layout pass")
        formSet = true
        landscape = l
        // a popover on its own rounded backing, sideways and upright (1.4.0, #535), nearly opaque with an edge so it shows
        // over the black margin too (1.4.1, #539: the translucent scrim vanished there and its chips seemed to float)
        backing = android.graphics.drawable.GradientDrawable().apply {
            setColor((backingAlpha shl 24) or (Theme.PANEL and 0xFFFFFF))
            cornerRadius = Theme.dp(12f)
            setStroke(maxOf(1, (Theme.dp(1f) * Theme.strokeScale).roundToInt()), Theme.TEXT_OFF)
        }
        box.background = backing
        ruler.setVertical(l)
        chips.setVertical(l)
        sub.setVertical(l)
        box.requestLayout()
    }

    private var backing: android.graphics.drawable.GradientDrawable? = null
    private var backingAlpha = POPOVER_ALPHA ushr 24

    /** The backing's alpha, 0-255 (1.4.5, #576: opaque over the readout column). Only repaints: safe inside a layout. */
    fun setBackingAlpha(alpha: Int) {
        if (alpha == backingAlpha) return
        backingAlpha = alpha
        backing?.setColor((alpha shl 24) or (Theme.PANEL and 0xFFFFFF))
    }

    val isOpen get() = mode != Mode.NONE

    /** The popover's size for what it holds now, px (1.4.0, #535): a column ([column]) or a strip, at most [avail] long. */
    fun popoverSize(column: Boolean, avail: Float): FloatArray {
        val d = Theme.dp(1f)
        val rows = listOf(chips, sub).count { it.visibility == View.VISIBLE }
        val n = maxOf(if (chips.visibility == View.VISIBLE) chips.count else 0, if (sub.visibility == View.VISIBLE) sub.count else 0)
        val keys = lock.visibility == View.VISIBLE || auto.visibility == View.VISIBLE
        val s = LayoutRules.popoverSize(column, ruler.visibility == View.VISIBLE, rows, n, keys, avail / d, rulerValues)
        return floatArrayOf(s[0] * d, s[1] * d)
    }

    fun openCell() = mode.cell

    fun openTool() = mode.tool

    fun toggleCell(cell: Int) {
        val m = Mode.entries.first { it.cell == cell }
        open(if (mode == m) Mode.NONE else m)
    }

    fun toggleTool(tool: Int) {
        val m = Mode.entries.firstOrNull { it.tool == tool && it != Mode.TOOLS } ?: Mode.TOOLS
        open(if (mode == m) Mode.NONE else m)
    }

    fun close() = open(Mode.NONE)

    /** Whether the stabiliser popover has said why it is off since it opened (1.4.1, #544). */
    private var stabWhySaid = false

    private fun open(m: Mode) {
        val was = mode
        mode = m
        stabWhySaid = false
        // the stabiliser popover's message goes with it (1.4.2, #548)
        if (was == Mode.STAB && m != Mode.STAB) a.hideToastIf(STAB_NONE)
        subTool = -1
        refresh()
        // the pause button moves beside an open panel sideways (#339); the storage card steps aside
        // under an open panel (#432): any change of panel, opened, closed or another one, lays the
        // screen out again, turned or not (1.1.6, #449)
        a.applyPanelForm()   // its form before the layout (1.4.1, #543)
        if (was != m) a.relayout()
        a.refreshReadouts()
        a.refreshTools()
    }

    // ------------------------------------------------------------------------------------------

    /** Rebuild the panel for the current mode from the current settings and lens. */
    fun refresh() {
        if (mode == Mode.NONE) {
            box.visibility = View.INVISIBLE
            return
        }
        box.visibility = View.VISIBLE
        for (v in arrayOf(chips, sub, ruler, lock, auto)) v.visibility = View.GONE
        ruler.setRulerEnabled(true)
        val rec = a.isRecording
        val cc = a.preview.cameraController
        when (mode) {
            Mode.LENS -> buildLens(rec)
            Mode.FPS -> buildFps(rec)
            Mode.SHUTTER -> buildShutter(cc)
            Mode.IRIS -> buildIris()
            Mode.ISO -> buildIso(cc)
            Mode.WB -> buildWb(cc, false)
            Mode.TINT -> buildWb(cc, true)
            Mode.ZOOM -> buildZoom()
            Mode.STAB -> buildStab()
            Mode.EV -> buildEv()
            Mode.FOCUS -> buildFocus(cc)
            Mode.TOOLS -> buildTools()
            Mode.LUT -> buildLut(rec)
            Mode.DRIVE -> buildDrive()
            Mode.FORMAT -> buildFormat()
            Mode.TIMER -> buildTimer()
            Mode.NONE -> Unit
        }
        box.requestLayout()
    }

    // ---- the Photo mode's panels (#273) ----

    /** What the second row of the drive panel holds: ints for counts, or a key's values. */
    private var subInts = IntArray(0)
    private var subKey = ""
    private var subStrings = emptyArray<String>()

    /** Drive: the drives as chips; the chosen one's counts (or kinds) below, and for interval and
     *  long exposure a ruler of how many / how long. */
    private fun buildDrive() {
        val busy = a.photo.busy
        val drives = PhotoRules.Drive.entries
        chips.setChips(drives.map { it.short }.toTypedArray(), null)
        chips.setDescriptions(drives.map { it.title }.toTypedArray())
        val d = a.photo.drive()
        drives.forEachIndexed { i, x ->
            chips.setOn(i, x == d)
            chips.setChipEnabled(i, !busy)
        }
        chips.visibility = View.VISIBLE
        subKey = ""
        subStrings = emptyArray()
        when (d) {
            PhotoRules.Drive.BURST -> subCounts(Prefs.BURST_N, PhotoRules.BURST_COUNTS, "×", "")
            PhotoRules.Drive.BRACKET -> {
                subCounts(Prefs.BRACKET_N, PhotoRules.BRACKET_COUNTS, "", " frames")
                // the EV step on the ruler
                rulerFloats = PhotoRules.BRACKET_STEPS.map { it.toFloat() }.toFloatArray()
                val now = Prefs.str(Prefs.BRACKET_STEP).toFloatOrNull() ?: 1f
                showRuler(rulerFloats.map { "±%.1f EV".format(Locale.US, it) }.toTypedArray(), BooleanArray(rulerFloats.size) { true },
                        0, rulerFloats.size - 1, rulerFloats.indices.minByOrNull { abs(rulerFloats[it] - now) } ?: 1, !busy)
            }
            PhotoRules.Drive.HDR -> subCounts(Prefs.HDR_N, PhotoRules.HDR_COUNTS, "", " frames")
            PhotoRules.Drive.INTERVAL -> {
                subCounts(Prefs.INTERVAL_S, PhotoRules.INTERVALS_S, "every ", " s")
                rulerInts = PhotoRules.INTERVAL_COUNTS
                val now = Prefs.integer(Prefs.INTERVAL_N)
                showRuler(rulerInts.map { if (it == 0) "until stopped" else "$it pictures" }.toTypedArray(), BooleanArray(rulerInts.size) { true },
                        0, rulerInts.size - 1, rulerInts.indexOf(now).coerceAtLeast(0), !busy)
            }
            PhotoRules.Drive.LONG -> {
                subKey = Prefs.LONG_KIND
                subStrings = PhotoRules.LongKind.entries.map { it.key }.toTypedArray()
                sub.setChips(PhotoRules.LongKind.entries.map { it.short }.toTypedArray(), null)
                sub.setDescriptions(PhotoRules.LongKind.entries.map { it.title }.toTypedArray())
                val k = a.photo.longKind()
                PhotoRules.LongKind.entries.forEachIndexed { i, x -> sub.setOn(i, x == k); sub.setChipEnabled(i, !busy) }
                sub.visibility = View.VISIBLE
                rulerInts = PhotoRules.LONG_SECONDS
                val now = Prefs.integer(Prefs.LONG_S)
                showRuler(rulerInts.map { if (it == 0) "until pressed" else "$it s" }.toTypedArray(), BooleanArray(rulerInts.size) { true },
                        0, rulerInts.size - 1, rulerInts.indexOf(now).coerceAtLeast(0), !busy)
            }
            PhotoRules.Drive.SINGLE -> Unit
        }
    }

    private fun subCounts(key: String, values: IntArray, prefix: String, suffix: String) {
        subKey = key
        subInts = values
        sub.setChips(values.map { "$prefix$it$suffix".trim() }.toTypedArray(), null)
        val now = Prefs.integer(key)
        values.forEachIndexed { i, v -> sub.setOn(i, v == now); sub.setChipEnabled(i, !a.photo.busy) }
        sub.visibility = View.VISIBLE
    }

    /** Format and shape: the file formats (RAW only where the lens gives it), then the shapes. */
    private fun buildFormat() {
        val busy = a.photo.busy
        val formats = PhotoRules.Format.entries
        val raw = a.currentLens?.caps?.raw == true
        chips.setChips(formats.map { it.short }.toTypedArray(), null)
        val eff = a.photo.effective()
        chips.setDescriptions(formats.map { f -> f.title + when {
            f.raw && !raw -> ", not available: this lens gives no RAW"
            f.raw && f == a.photo.chosenFormat() && eff.note != null -> ", " + eff.note
            else -> ""
        } }.toTypedArray())
        val f = a.photo.chosenFormat()
        // which still formats this phone can write (the encoder list, once read)
        // the same rule as Settings' Photo format (#338)
        val offered = app.reelmark.camera.rec.ClipRecorder.encoderListOrNull()?.let { enc ->
            RawRules.photoFormatOptions(raw, app.reelmark.camera.rec.Formats.stills(enc, android.os.Build.VERSION.SDK_INT, raw,
                    app.reelmark.camera.rec.JxlNative.loaded, StillSpeed.map())).associate { it.key to it.available }
        }
        formats.forEachIndexed { i, x ->
            chips.setOn(i, x == f)
            chips.setChipEnabled(i, !busy && (!x.raw || raw) && offered?.get(x.key) != false)
        }
        chips.visibility = View.VISIBLE
        val asp = PhotoRules.Aspect.entries
        sub.setChips(asp.map { it.title }.toTypedArray(), null)
        val now = a.photo.aspect()
        asp.forEachIndexed { i, x -> sub.setOn(i, x == now); sub.setChipEnabled(i, !busy) }
        sub.visibility = View.VISIBLE
    }

    private fun buildTimer() {
        val t = PhotoRules.TIMERS
        chips.setChips(t.map { if (it == 0) "Off" else "$it s" }.toTypedArray(), null)
        chips.setDescriptions(t.map { if (it == 0) "Self-timer off" else "Self-timer $it seconds" }.toTypedArray())
        val now = Prefs.integer(Prefs.PHOTO_TIMER)
        t.forEachIndexed { i, v -> chips.setOn(i, v == now); chips.setChipEnabled(i, !a.photo.busy) }
        chips.visibility = View.VISIBLE
    }

    private fun onPhotoChip(i: Int) {
        if (a.photo.busy) return
        when (mode) {
            Mode.DRIVE -> {
                val was = a.photo.drive()
                val d = PhotoRules.Drive.entries.getOrNull(i) ?: return
                Prefs.put(Prefs.PHOTO_DRIVE, d.key)
                // a long exposure runs on the video session: the engine changes sessions
                a.modeChanged(false)
                if (was != d) a.showToast(d.title)
            }
            Mode.FORMAT -> {
                val was = a.photo.chosenFormat()
                val f = PhotoRules.Format.entries.getOrNull(i) ?: return
                Prefs.put(Prefs.PHOTO_FORMAT, f.key)
                // the RAW stream is part of the session only with a RAW format
                if (was.raw != f.raw) a.modeChanged(true)
            }
            Mode.TIMER -> Prefs.put(Prefs.PHOTO_TIMER, PhotoRules.TIMERS.getOrElse(i) { 0 })
            else -> Unit
        }
        a.refreshShutter()
    }

    private fun onPhotoSubChip(i: Int) {
        if (a.photo.busy) return
        when (mode) {
            Mode.DRIVE -> when {
                subStrings.isNotEmpty() -> Prefs.put(subKey, subStrings.getOrElse(i) { subStrings[0] })
                subKey.isNotEmpty() -> {
                    Prefs.put(subKey, subInts.getOrElse(i) { subInts[0] })
                    a.modeChanged(false)   // a new count reaches the engine's burst set-up
                }
            }
            Mode.FORMAT -> {
                val asp = PhotoRules.Aspect.entries.getOrNull(i) ?: return
                if (asp == a.photo.aspect()) return
                Prefs.put(Prefs.PHOTO_ASPECT, asp.key)
                a.modeChanged(true)   // another picture size, and the box takes the new shape
            }
            else -> Unit
        }
        a.refreshShutter()
    }

    private fun onPhotoRuler(index: Int, settled: Boolean) {
        if (!settled || a.photo.busy) return
        when (a.photo.drive()) {
            PhotoRules.Drive.BRACKET -> {
                Prefs.put(Prefs.BRACKET_STEP, "%.1f".format(Locale.US, rulerFloats[index]))
                a.modeChanged(false)
            }
            PhotoRules.Drive.INTERVAL -> Prefs.put(Prefs.INTERVAL_N, rulerInts[index])
            PhotoRules.Drive.LONG -> Prefs.put(Prefs.LONG_S, rulerInts[index])
            else -> Unit
        }
        a.refreshShutter()
    }

    /** How many steps the ruler shown has (1.4.1, #539: a short ruler makes a short popover). */
    private var rulerValues = 100

    private fun showRuler(labels: Array<String>, major: BooleanArray, lo: Int, hi: Int, index: Int, enabled: Boolean = true) {
        rulerValues = maxOf(1, hi - lo + 1)
        ruler.accessibilityName = rulerName(mode)   // read by TalkBack with the value (#242)
        ruler.setItems(labels, major, lo, hi, index)
        ruler.setRulerEnabled(enabled)
        ruler.visibility = View.VISIBLE
    }

    private fun showKey(k: SideKey, on: Boolean) {
        k.visibility = View.VISIBLE
        k.setOn(on)
    }

    private fun buildLens(rec: Boolean) {
        lensChips.clear()
        lensChips.addAll(a.lenses.all())
        chips.setChips(Array(lensChips.size) { lensChips[it].shortLabel() + " " + lensChips[it].equivMm + "mm" },
                IntArray(lensChips.size) { if (lensChips[it].front) Icons.LENS_FRONT else Icons.LENS })
        lensChips.forEachIndexed { i, l ->
            chips.setOn(i, l === a.currentLens)
            chips.setChipEnabled(i, !rec && !a.capturingNow())   // not during a capture either (#336)
        }
        chips.visibility = View.VISIBLE
    }

    /** The colour pipeline: how the LUT is used (chips) and which LUT (the second row). Changing
     *  either is live, also while recording only the screen changes (the clip keeps its press-time
     *  colour, so both rows are locked then). */
    private fun buildLut(rec: Boolean) {
        // short enough for the landscape column; the screen shows the look in both LUT modes
        // HLG clips have no look or log: only "No LUT" is on and can be chosen (#164)
        val blocked = a.colour.blockedReason() != null
        val cur = if (blocked) "none" else Prefs.str(Prefs.COLOUR_MODE)
        // with the log in the clip and a proxy, the proxy can carry the look on its own (#212)
        val proxyChip = !blocked && cur == "log" && Prefs.bool(Prefs.PROXY)
        val modes = if (proxyChip) arrayOf("No LUT", "Look in clip", "Log in clip", "Look in proxy")
        else arrayOf("No LUT", "Look in clip", "Log in clip")
        chips.setChips(modes, null)
        listOf("none", "look", "log").forEachIndexed { i, k ->
            chips.setOn(i, k == cur)
            chips.setChipEnabled(i, !rec && (i == 0 || !blocked))
        }
        if (proxyChip) {
            chips.setOn(PROXY_LOOK_CHIP, Prefs.bool(Prefs.LOOK_IN_PROXY))
            chips.setChipEnabled(PROXY_LOOK_CHIP, !rec)
        }
        chips.visibility = View.VISIBLE
        if (blocked) {
            // the reason, where the LUTs would be (greyed chips take no taps)
            // short enough for the landscape column; Settings gives the whole reason
            sub.setChips(arrayOf("Not with HLG"), null)
            sub.setChipEnabled(0, false)
            sub.visibility = View.VISIBLE
            lutIds = emptyList()
            return
        }
        if (cur == "none") return
        val entries = app.reelmark.camera.colour.LutLibrary.entries()
        val lut = Prefs.str(Prefs.LUT)
        // a page of looks at a time, with ‹ and › to turn (0.4.0: 18 built-in looks and the
        // person's own would make a single row unreadable); it opens on the current look's page
        if (lutPage < 0) lutPage = maxOf(0, entries.indexOfFirst { it.id == lut }) / LUT_PAGE
        lutPage = lutPage.coerceIn(0, maxOf(0, (entries.size - 1) / LUT_PAGE))
        val page = lutPageIds(entries.map { it.id }, lutPage)
        lutIds = page
        sub.setChips(page.map { id ->
            when (id) {
                LUT_PREV -> "‹"
                LUT_NEXT -> "›"
                else -> entries.first { it.id == id }.title.removePrefix("RM ")
            }
        }.toTypedArray(), null)
        sub.setDescriptions(page.map { id ->
            when (id) {
                LUT_PREV -> "Previous looks"
                LUT_NEXT -> "More looks"
                else -> entries.first { it.id == id }.title
            }
        }.toTypedArray())
        lutIds.forEachIndexed { i, id ->
            sub.setOn(i, id == lut)
            sub.setChipEnabled(i, !rec || id == LUT_PREV || id == LUT_NEXT)
        }
        sub.visibility = View.VISIBLE
    }

    /** The page of looks shown (-1: the current look's page, worked out at the next build). */
    private var lutPage = -1

    /** Frame rates the current lens can run in a normal session (its own ranges, #39) that the
     *  engine also has a video profile for. High-speed rates (120/240) aren't offered: a
     *  constrained high-speed session can't carry the recording pipeline yet (#162). */
    fun supportedFps(): List<Int> {
        val lens = a.currentLens
        val open = a.preview.cameraController != null
        val list = LensCatalog.offeredFps(lens?.fpsRanges) { f ->
            try {
                if (!open) f <= 30
                else a.preview.getSupportedVideoQuality(f.toString()).isNotEmpty()
            } catch (_: Exception) {
                false   // an fps the engine can't evaluate is simply not offered
            }
        }
        // slow motion (#162): the lens's high-speed rates, recorded as direct takes through a
        // constrained high-speed session, where the engine has a recording size for them
        val hs = if (!open) emptyList() else TakeKind.highSpeedRates(lens?.capsOrNull()?.highSpeedFps().orEmpty(), list.maxOrNull() ?: 30).filter { f ->
            try {
                a.preview.getSupportedVideoQuality(f.toString()).isNotEmpty()
            } catch (_: Exception) {
                false
            }
        }
        val all = list + hs
        if (open) {
            fpsSeen = all
            fpsSeenLens = lens
        }
        if (open) return all
        // while the camera reopens for a new rate, the rates this lens offered stay offered, so
        // the ruler doesn't jump back to 24 fps for a moment (B6, the real-phone run)
        return fpsWhileReopening(fpsSeen, fpsSeenLens === lens && lens != null, open, list)
    }

    /** The rates the camera offered when it was last open with this lens (B6). */
    private var fpsSeen: List<Int>? = null
    private var fpsSeenLens: LensCatalog.Lens? = null

    private fun buildFps(rec: Boolean) {
        rulerInts = supportedFps().toIntArray()
        val cur = rulerInts.indexOf(Prefs.integer(Prefs.FPS)).coerceAtLeast(0)
        showRuler(Array(rulerInts.size) { rulerInts[it].toString() }, BooleanArray(rulerInts.size) { true },
                0, rulerInts.size - 1, cur, !rec)
        // the resolutions this lens records at this rate, 4K where the phone has it (A3: the
        // real-phone run never left 1080p, the choice was only in Settings)
        resIds = try {
            a.preview.getSupportedVideoQuality(Prefs.integer(Prefs.FPS).toString())
        } catch (_: Exception) {
            emptyList()
        }
        // the timelapse as one chip that steps through its choices (1.4.1, #539: a second column of seven chips made the
        // popover ~650 x 830 px over the picture); the size line only in the upright strip, where it has room
        val lapse: List<Double> = if (!a.preview.isVideoHighSpeed) TakeKind.LAPSE_S.toList() else emptyList()
        val nowLapse = Prefs.str(Prefs.LAPSE_S).toDoubleOrNull() ?: 0.0
        lapseChip = -1
        if (resIds.isNotEmpty()) {
            // the clip's size line at the end (0.5.0): Mb/s, MB a minute, GB an hour
            val line = if (landscape) null else a.sizeLine()
            // the chip shows MB a minute (readable at its width); TalkBack reads the whole line
            val sizeChip = listOfNotNull(line?.split(" · ")?.getOrNull(1))
            val lapseLabel = if (lapse.isEmpty()) emptyList() else listOf(lapseLabel(nowLapse))
            chips.setChips(Array(resIds.size) { resolutionLabel(resIds[it]) } + sizeChip + lapseLabel, null)
            chips.setDescriptions((Array(resIds.size) { "Resolution " + resolutionLabel(resIds[it]) } +
                    sizeChip.map { "The clip takes $line" } + lapseLabel.map { "Timelapse: ${lapseSpoken(nowLapse)}. Tap for the next" }))
            val now = a.preview.videoQualityHander?.getCurrentVideoQuality() ?: Prefs.str(Prefs.QUALITY)
            chips.setOnlyOn(resIds.indexOf(now))
            for (i in resIds.indices) chips.setChipEnabled(i, !rec)
            if (sizeChip.isNotEmpty()) chips.setChipEnabled(resIds.size, false)
            if (lapse.isNotEmpty()) {
                lapseChip = resIds.size + sizeChip.size
                chips.setOn(lapseChip, nowLapse > 0)
                chips.setChipEnabled(lapseChip, !rec)
            }
            chips.visibility = View.VISIBLE
        } else if (lapse.isNotEmpty()) {
            chips.setChips(arrayOf(lapseLabel(nowLapse)), null)
            lapseChip = 0
            chips.setOn(0, nowLapse > 0)
            chips.setChipEnabled(0, !rec)
            chips.visibility = View.VISIBLE
        }
    }

    /** The frame-rate popover's timelapse chip (-1: none), which steps through TakeKind.LAPSE_S (1.4.1, #539). */
    private var lapseChip = -1

    private fun lapseLabel(v: Double) = if (v <= 0.0) "Lapse off" else "Lapse " + (if (v < 1) "${v}s" else "${v.toInt()}s")

    private fun lapseSpoken(v: Double) = if (v <= 0.0) "off" else "a frame every ${if (v < 1) v.toString() else v.toInt().toString()} seconds"

    /** The resolutions offered in the frame-rate panel (engine quality ids). */
    private var resIds: List<String> = emptyList()

    private fun resolutionLabel(id: String): String = try {
        val p = a.preview.getCamcorderProfile(id)
        resolutionName(maxOf(p.videoFrameWidth, p.videoFrameHeight), minOf(p.videoFrameWidth, p.videoFrameHeight))
    } catch (_: Exception) {
        a.preview.getCamcorderProfileDescriptionShort(id)
    }

    /** First and last index whose value lies within the lens's range, or the whole ruler. */
    private inline fun range(n: Int, inside: (Int) -> Boolean): Pair<Int, Int> {
        val lo = (0 until n).firstOrNull(inside) ?: return 0 to n - 1
        return lo to (0 until n).last(inside)
    }

    private fun buildShutter(cc: CameraController?) {
        val fps = Prefs.integer(Prefs.FPS)
        val angle = Prefs.bool(Prefs.SHUTTER_ANGLE)
        val min = a.expMin()
        val max = a.expMax()
        val cur = if (Prefs.bool(Prefs.SHUTTER_AUTO) && cc != null && cc.captureResultHasExposureTime())
            cc.captureResultExposureTime() else a.clampExposure(Prefs.lng(Prefs.EXPOSURE_NS))
        val photo = a.photo.on
        val v = if (angle && !photo) LongArray(ANGLES.size) { (ANGLES[it] / 360.0 / fps * 1e9).roundToLong() }
        // photos: whole seconds too, as far as the lens goes (#273)
        else if (photo) PHOTO_SHUTTER_NS
        else LongArray(SHUTTER_DEN.size) { 1_000_000_000L / SHUTTER_DEN[it] }
        rulerLongs = v
        var best = 0
        for (i in v.indices)
            if (abs(ln(v[i] / cur.toDouble())) < abs(ln(v[best] / cur.toDouble()))) best = i
        val (lo, hi) = range(v.size) { v[it] in min..max }
        val locked = Prefs.bool(Prefs.SHUTTER_LOCK)
        showRuler(Array(v.size) { CineActivity.shutterText(v[it], fps, angle) }, BooleanArray(v.size) { true }, lo, hi, best, !locked)
        showKey(lock, locked)
    }

    private fun buildIris() {
        val l = a.currentLens
        val ap = l?.apertures
        if (l == null || ap == null || !l.hasIris()) {
            close()
            return
        }
        rulerFloats = ap.sortedArray()
        val pref = Prefs.flt(Prefs.APERTURE)
        val cur = rulerFloats.indexOfLast { abs(it - pref) < 0.05f }.coerceAtLeast(0)
        showRuler(Array(rulerFloats.size) { String.format(Locale.US, "f%.1f", rulerFloats[it]) },
                BooleanArray(rulerFloats.size) { true }, 0, rulerFloats.size - 1, cur)
    }

    private fun buildIso(cc: CameraController?) {
        val min = a.isoMin()
        val max = a.isoMax()
        val cur = if (Prefs.bool(Prefs.ISO_AUTO) && cc != null && cc.captureResultHasIso()) cc.captureResultIso()
        else a.clampIso(Prefs.integer(Prefs.ISO))
        rulerInts = ISO_STOPS
        var best = 0
        for (i in ISO_STOPS.indices)
            if (abs(ISO_STOPS[i] - cur) < abs(ISO_STOPS[best] - cur)) best = i
        val (lo, hi) = range(ISO_STOPS.size) { ISO_STOPS[it] in min..max }
        val locked = Prefs.bool(Prefs.ISO_LOCK)
        // whole stops (25, 50, 100, 200 ...) get labels; third stops are short ticks
        showRuler(Array(ISO_STOPS.size) { ISO_STOPS[it].toString() },
                BooleanArray(ISO_STOPS.size) { ISO_STOPS[it] % 25 == 0 && Integer.bitCount(ISO_STOPS[it] / 25) == 1 },
                lo, hi, best, !locked)
        // presets within the lens's range
        chipInts = ISO_PRESETS.filter { it in min..max }.toIntArray()
        chips.setChips(Array(chipInts.size) { chipInts[it].toString() }, null)
        val auto = Prefs.bool(Prefs.ISO_AUTO)
        chipInts.forEachIndexed { i, v -> chips.setOn(i, !auto && v == cur) }
        chips.visibility = View.VISIBLE
        showKey(lock, locked)
    }

    private fun buildWb(cc: CameraController?, tint: Boolean) {
        chips.setChips(WB_PRESET_NAMES, null)
        val k = Prefs.integer(Prefs.WB_K)
        val wbAuto = Prefs.bool(Prefs.WB_AUTO)
        WB_PRESETS.forEachIndexed { i, v -> chips.setOn(i, !wbAuto && v == k) }
        chips.visibility = View.VISIBLE
        val locked = Prefs.bool(Prefs.WB_LOCK)
        if (tint) {
            rulerInts = IntArray(101) { it - 50 }
            showRuler(Array(101) { (if (rulerInts[it] > 0) "+" else "") + rulerInts[it] }, BooleanArray(101) { rulerInts[it] % 10 == 0 },
                    0, 100, Prefs.integer(Prefs.TINT) + 50, !locked)
        } else {
            var minK = 2500
            var maxK = 10000
            if (a.preview.supportsWhiteBalanceTemperature()) {
                minK = maxOf(minK, a.preview.minimumWhiteBalanceTemperature)
                maxK = minOf(maxK, a.preview.maximumWhiteBalanceTemperature)
            }
            val n = (10000 - 2000) / 50 + 1
            rulerInts = IntArray(n) { 2000 + it * 50 }
            val now = if (wbAuto) a.liveWbK() else k   // what the auto white balance uses (1.4.0, #526)
            var lo = 0
            var hi = n - 1
            var cur = 0
            for (i in 0 until n) {
                if (rulerInts[i] < minK) lo = i + 1
                if (rulerInts[i] <= maxK) hi = i
                if (abs(rulerInts[i] - now) < abs(rulerInts[cur] - now)) cur = i
            }
            showRuler(Array(n) { rulerInts[it].toString() + "K" }, BooleanArray(n) { rulerInts[it] % 500 == 0 },
                    minOf(lo, hi), hi, cur, !locked)
        }
        showKey(lock, locked)
        showKey(auto, wbAuto)
    }

    /** The zoom panel drives Reelmark's own zoom (the lens can't zoom itself, #498). */
    private var digital = false

    private fun buildZoom() {
        // the lens's own zoom, or Reelmark's crop where it has none (1.3.0, #498)
        digital = !a.canZoom() && !a.preview.isVideoHighSpeed
        val can = a.canZoom() || digital
        val steps = DigitalZoom.steps()
        val maxIdx = when {
            digital -> steps.size - 1
            can -> a.preview.maxZoom
            else -> 0
        }
        rulerFloats = FloatArray(maxIdx + 1) { if (digital) steps[it] else if (can) a.preview.getZoomRatio(it) else 1f }
        val r = rulerFloats
        val labels = Array(maxIdx + 1) { String.format(Locale.US, if (r[it] < 10) "%.1fx" else "%.0fx", r[it]) }
        val major = BooleanArray(maxIdx + 1) { it == 0 || it == maxIdx || abs(r[it] - r[it].roundToInt()) < 0.051f }
        var cur = if (digital) indexOfRatio(DigitalZoom.factor) else Prefs.integer(Prefs.ZOOM)
        if (cur < 0) cur = indexOfRatio(1f)
        showRuler(labels, major, 0, maxIdx, minOf(cur, maxIdx), can)
        if (!can) {
            // said plainly, not a ruler that silently does nothing (1.3.0, #498)
            chipInts = IntArray(0)
            chips.setChips(arrayOf(if (a.preview.isVideoHighSpeed) ControlRules.NO_ZOOM_SLOWMO else ControlRules.NO_ZOOM), null)
            chips.setChipEnabled(0, false)
            chips.visibility = View.VISIBLE
            return
        }
        // quick jumps to whole ratios
        val p = ArrayList<Int>()
        var last = -1f
        for (want in floatArrayOf(0.5f, 1f, 2f, 3f, 5f, 10f)) {
            val idx = indexOfRatio(want)
            if (abs(r[idx] - want) < 0.06f && r[idx] != last) {
                p.add(idx)
                last = r[idx]
            }
        }
        chipInts = p.toIntArray()
        chips.setChips(Array(chipInts.size) { labels[chipInts[it]].replace(".0x", "x") }, null)
        chipInts.forEachIndexed { i, v -> chips.setOn(i, v == cur) }
        chips.visibility = View.VISIBLE
    }

    private fun indexOfRatio(r: Float): Int {
        var best = 0
        for (i in rulerFloats.indices)
            if (abs(rulerFloats[i] - r) < abs(rulerFloats[best] - r)) best = i
        return best
    }

    private fun buildStab() {
        val can = a.preview.supportsVideoStabilization()
        val caps = a.currentLens?.caps ?: LensCaps.EMPTY
        // Off / On, plus Android's preview stabilisation and the lens's optical stabilisation
        // where this lens lists them
        stabChips = listOfNotNull("off", "on", if (2 in caps.videoStabModes) "preview" else null, if (1 in caps.oisModes) "ois" else null)
        // a dim On says why (1.4.1, #544), once when the popover opens
        if (!can && !stabWhySaid) {
            stabWhySaid = true
            a.showToast(STAB_NONE)
        }
        chips.setChips(stabChips.map {
            when (it) {
                "off" -> "Off"
                "on" -> "On"
                "preview" -> "Preview"
                else -> "Optical"
            }
        }.toTypedArray(), null)
        val on = Prefs.bool(Prefs.STAB) && can
        val preview = on && Prefs.bool(Prefs.STAB_PREVIEW)
        stabChips.forEachIndexed { i, k ->
            chips.setOn(i, when (k) {
                "off" -> !on
                "on" -> on && !preview
                "preview" -> preview
                else -> Prefs.str(Prefs.OIS_MODE) == "1"
            })
            // changing it reopens the camera: locked while recording (#30); optical is live
            chips.setChipEnabled(i, when (k) {
                "off" -> !a.isRecording
                "ois" -> true
                else -> can && !a.isRecording
            })
        }
        chips.visibility = View.VISIBLE
    }

    private fun buildEv() {
        val has = a.preview.supportsExposures()
        val min = if (has) a.preview.minimumExposure else 0
        val max = if (has) a.preview.maximumExposure else 0
        val step = if (has) a.preview.exposureStep else 1f / 3f
        val n = max - min + 1
        rulerInts = IntArray(n) { min + it }
        val labels = Array(n) {
            val ev = rulerInts[it] * step
            (if (ev > 0) "+" else "") + String.format(Locale.US, "%.1f", ev)
        }
        val major = BooleanArray(n) {
            val ev = rulerInts[it] * step
            abs(ev * 2 - (ev * 2).roundToInt()) < 0.01f
        }
        // compensation only works while the camera sets the exposure itself
        showRuler(labels, major, 0, n - 1, Prefs.integer(Prefs.EV) - min, a.autoExposure() && n > 1)
        showKey(auto, a.autoExposure())
        // exposure lock and the torch, where the lens has them
        val caps = a.currentLens?.caps ?: LensCaps.EMPTY
        evChips = listOfNotNull(if (caps.aeLock) Prefs.AE_LOCK else null, if (caps.flash) Prefs.TORCH else null)
        if (evChips.isNotEmpty()) {
            chips.setChips(evChips.map { if (it == Prefs.AE_LOCK) "AE lock" else "Torch" }.toTypedArray(), null)
            evChips.forEachIndexed { i, k -> chips.setOn(i, Prefs.bool(k)) }
            chips.visibility = View.VISIBLE
        }
        // the exposure modes and the two custom slots (0.5.0): A, P, M, C1, C2, and keep as C1 / C2
        val now = a.camMode()
        sub.setChips(arrayOf("A", "P", "M", "C1", "C2", "Save C1", "Save C2"), null)
        sub.setDescriptions(ControlRules.CamMode.entries.map { it.title }.toTypedArray() + arrayOf("Keep these settings as Custom 1", "Keep these settings as Custom 2"))
        ControlRules.CamMode.entries.forEachIndexed { i, m -> sub.setOn(i, m == now) }
        sub.visibility = View.VISIBLE
    }

    private var evChips = emptyList<String>()

    private fun buildFocus(cc: CameraController?) {
        val minDist = a.preview.minimumFocusDistance
        val manual = a.preview.supportsFocus() && minDist > 0
        // ruler in dioptres from infinity (0) to the lens's closest focus, labelled in metres
        val n = 41
        rulerFloats = FloatArray(n) { if (manual) minDist * it / (n - 1) else 0f }
        val now = if (Prefs.bool(Prefs.FOCUS_AUTO) && cc != null && cc.captureResultHasFocusDistance())
            cc.captureResultFocusDistance() else Prefs.flt(Prefs.FOCUS_DIST)
        var cur = 0
        for (i in 0 until n)
            if (abs(rulerFloats[i] - now) < abs(rulerFloats[cur] - now)) cur = i
        val labels = Array(n) {
            val dpt = rulerFloats[it]
            if (dpt <= 0.001f) "∞" else String.format(Locale.US, if (1f / dpt >= 10) "%.0fm" else "%.1fm", 1f / dpt)
        }
        showRuler(labels, BooleanArray(n) { it % 10 == 0 }, 0, n - 1, cur, manual)
        showKey(auto, Prefs.bool(Prefs.FOCUS_AUTO))
    }

    private fun buildTools() {
        chips.setChips(Array(TOOL_KEYS.size) { "" }, TOOL_ICONS)
        chips.setDescriptions(TOOL_DESCRIPTIONS)   // icon-only chips, named for TalkBack (#242)
        TOOL_KEYS.forEachIndexed { i, k -> chips.setOn(i, Prefs.bool(k)) }
        chips.visibility = View.VISIBLE
        buildToolOptions()
    }

    private fun buildToolOptions() {
        val opt = TOOL_OPTIONS.getOrNull(subTool)
        if (opt == null) {
            sub.visibility = View.GONE
            return
        }
        sub.setChips(opt.labels, null)
        val now = if (opt.isInt) Prefs.integer(opt.key).toString() else Prefs.str(opt.key)
        opt.values.forEachIndexed { i, v -> sub.setOn(i, v == now) }
        sub.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------------------------------------
    // input

    /** Debug (1.3.0, #497): a tap on chip [i], as a finger's. */
    internal fun tapChipForTest(i: Int) = onChip(i)

    /** Debug (1.3.0, #497): which tools are on and whose settings show. */
    internal fun toolsStateForTest(): String =
            "on " + TOOL_KEYS.indices.filter { Prefs.bool(TOOL_KEYS[it]) }.joinToString(",") + ", settings of " + subTool +
                    (if (sub.visibility == View.VISIBLE) " shown" else " hidden")

    private fun onChip(i: Int) {
        val cc = a.preview.cameraController
        if (mode == Mode.DRIVE || mode == Mode.FORMAT || mode == Mode.TIMER) {
            onPhotoChip(i)
            refresh()
            a.refreshTools()
            a.refreshReadouts()
            return
        }
        when (mode) {
            Mode.LENS -> a.selectLens(lensChips[i])
            Mode.FPS -> if (i == lapseChip) {
                // the timelapse chip steps to the next choice (1.4.1, #539)
                if (!a.isRecording) {
                    val v = PhotoRules.nextLapse(Prefs.str(Prefs.LAPSE_S).toDoubleOrNull() ?: 0.0, TakeKind.LAPSE_S.toList())
                    Prefs.put(Prefs.LAPSE_S, if (v == 0.0) "0" else v.toString())
                    a.prepareRecorder()
                    a.showToast(if (v > 0) "Timelapse: a frame every ${if (v < 1) v.toString() else v.toInt().toString()} s, no sound" else "Timelapse off")
                }
            } else resIds.getOrNull(i)?.let { id ->
                if (a.isRecording || id == Prefs.str(Prefs.QUALITY)) return@let
                Prefs.put(Prefs.QUALITY, id)
                a.preview.reopenCamera()   // the stream follows the new size; the next clip is prepared then
            }
            Mode.ISO -> {
                if (Prefs.bool(Prefs.ISO_LOCK)) return
                setManualIso(chipInts[i])
            }
            Mode.WB, Mode.TINT -> {
                if (Prefs.bool(Prefs.WB_LOCK)) return
                Prefs.edit().putBoolean(Prefs.WB_AUTO, false).putInt(Prefs.WB_K, WB_PRESETS[i]).apply()
                applyWb()
            }
            Mode.ZOOM -> {
                val z = chipInts.getOrNull(i) ?: return   // the "can't zoom" note has no step
                if (digital) a.setDigitalZoom(rulerFloats[z]) else {
                    Prefs.put(Prefs.ZOOM, z)
                    a.preview.zoomTo(z, true, true)
                }
            }
            Mode.STAB -> when (val k = stabChips.getOrNull(i)) {
                // optical: a request key, live
                "ois" -> {
                    Prefs.put(Prefs.OIS_MODE, if (Prefs.str(Prefs.OIS_MODE) == "1") "0" else "1")
                    a.applyRequestKeys()
                }
                // never reopen the camera mid-clip, nor when nothing changes (#30)
                else -> {
                    val wantOn = k != "off"
                    val wantPreview = k == "preview"
                    if (!a.isRecording && (Prefs.bool(Prefs.STAB) != wantOn || Prefs.bool(Prefs.STAB_PREVIEW) != wantPreview)) {
                        Prefs.edit().putBoolean(Prefs.STAB, wantOn).putBoolean(Prefs.STAB_PREVIEW, wantPreview).apply()
                        if (cc != null)
                            a.preview.reopenCamera()
                    }
                }
            }
            Mode.EV -> evChips.getOrNull(i)?.let { k ->
                Prefs.put(k, !Prefs.bool(k))
                a.applyRequestKeys()
            }
            Mode.LUT -> if (!a.isRecording) {
                val why = a.colour.blockedReason()
                if (why != null && i != 0) {
                    a.showToast(why)
                    return
                }
                if (i == PROXY_LOOK_CHIP) {   // "Look in proxy" on or off (#212)
                    Prefs.put(Prefs.LOOK_IN_PROXY, !Prefs.bool(Prefs.LOOK_IN_PROXY))
                    a.colour.refresh()
                    refresh()
                    return
                }
                Prefs.put(Prefs.COLOUR_MODE, arrayOf("none", "look", "log")[i])
                a.colour.refresh()
                a.applyRequestKeys()   // a tone-curve quality only applies without a curve
            }
            Mode.TOOLS -> {
                val k = TOOL_KEYS[i]
                // a tool already on shows its settings rather than turning off (1.3.0, #497)
                val (on, shown) = ControlRules.toolTap(i, Prefs.bool(k), subTool, TOOL_OPTIONS.getOrNull(i) != null)
                Prefs.put(k, on)
                subTool = shown
                a.applyAnalysis()
                a.refreshTools()
            }
            else -> Unit
        }
        refresh()
        a.refreshReadouts()
    }

    private fun onSubChip(i: Int) {
        if (mode == Mode.EV) {   // A / P / M / C1 / C2, or keep as C1 / C2
            when (i) {
                in 0..4 -> a.setCamMode(ControlRules.CamMode.entries[i])
                5 -> a.saveSlot(ControlRules.CamMode.C1)
                6 -> a.saveSlot(ControlRules.CamMode.C2)
            }
            refresh()
            a.refreshReadouts()
            a.refreshTools()
            return
        }
        if (mode == Mode.FPS) {   // timelapse
            if (a.isRecording) return
            val v = TakeKind.LAPSE_S.getOrNull(i) ?: return
            Prefs.put(Prefs.LAPSE_S, if (v == 0.0) "0" else v.toString())
            a.prepareRecorder()
            if (v > 0) a.showToast("Timelapse: a frame every ${if (v < 1) v.toString() else v.toInt().toString()} s, no sound")
            refresh()
            a.refreshReadouts()
            return
        }
        if (mode == Mode.DRIVE || mode == Mode.FORMAT) {
            onPhotoSubChip(i)
            refresh()
            return
        }
        if (mode == Mode.LUT) {
            val id = lutIds.getOrNull(i) ?: return
            if (id == LUT_PREV || id == LUT_NEXT) {   // turn the page of looks
                lutPage += if (id == LUT_NEXT) 1 else -1
                refresh()
                return
            }
            if (a.isRecording) return
            a.colour.retryIfFailed(id)   // a re-tap after a failed load tries again (#200)
            Prefs.put(Prefs.LUT, id)
            a.colour.refresh()
            refresh()
            return
        }
        val opt = TOOL_OPTIONS.getOrNull(subTool) ?: return
        val v = opt.values[i]
        if (opt.isInt) Prefs.put(opt.key, v.toInt()) else Prefs.put(opt.key, v)
        a.applyAnalysis()
        refresh()
    }

    override fun onRulerChanged(ruler: RulerView, index: Int, settled: Boolean) {
        isDragging = !settled
        when (mode) {
            Mode.FPS ->
                if (settled && !a.isRecording && rulerInts[index] != Prefs.integer(Prefs.FPS)) {   // reopens the camera (#30)
                    Prefs.put(Prefs.FPS, rulerInts[index])
                    // shutter may now be longer than a frame
                    Prefs.put(Prefs.EXPOSURE_NS, a.clampExposure(Prefs.lng(Prefs.EXPOSURE_NS)))
                    a.preview.reopenCamera()
                }
            Mode.SHUTTER -> setManualShutter(rulerLongs[index])
            Mode.IRIS -> {
                Prefs.put(Prefs.APERTURE, rulerFloats[index])
                a.preview.cameraController?.setAperture(rulerFloats[index])
            }
            Mode.ISO -> setManualIso(rulerInts[index])
            Mode.WB -> {
                Prefs.edit().putBoolean(Prefs.WB_AUTO, false).putInt(Prefs.WB_K, rulerInts[index]).apply()
                applyWb()
            }
            Mode.TINT -> {
                Prefs.edit().putBoolean(Prefs.WB_AUTO, false).putInt(Prefs.TINT, rulerInts[index]).apply()
                applyWb()
            }
            Mode.ZOOM -> if (digital) a.setDigitalZoom(rulerFloats[index]) else {
                Prefs.put(Prefs.ZOOM, index)
                a.preview.zoomTo(index, false, false)
            }
            Mode.EV -> {
                Prefs.put(Prefs.EV, rulerInts[index])
                a.preview.setExposure(rulerInts[index])
            }
            Mode.FOCUS -> {
                Prefs.edit().putBoolean(Prefs.FOCUS_AUTO, false).putFloat(Prefs.FOCUS_DIST, rulerFloats[index]).apply()
                applyFocus()
            }
            Mode.DRIVE -> onPhotoRuler(index, settled)
            else -> Unit
        }
        if (settled)
            refresh()
        a.refreshReadouts()
        a.refreshTools()
    }

    private fun onLock() {
        val k = when (mode) {
            Mode.SHUTTER -> Prefs.SHUTTER_LOCK
            Mode.ISO -> Prefs.ISO_LOCK
            else -> Prefs.WB_LOCK
        }
        val on = !Prefs.bool(k)
        Prefs.put(k, on)
        if (k == Prefs.WB_LOCK && Prefs.bool(Prefs.WB_AUTO) && a.preview.supportsWhiteBalanceLock()
                && a.preview.isWhiteBalanceLocked != on)
            a.preview.toggleWhiteBalanceLock()
        refresh()
        a.refreshReadouts()
    }

    private fun onAuto() {
        when (mode) {
            Mode.WB, Mode.TINT -> {
                val on = !Prefs.bool(Prefs.WB_AUTO)
                Prefs.edit().putBoolean(Prefs.WB_AUTO, on).putBoolean(Prefs.WB_LOCK, false).apply()
                // auto off: the manual white balance starts from what auto was using (1.4.0, #526)
                if (!on) Prefs.put(Prefs.WB_K, (a.liveWbK() / 50f).roundToInt() * 50)
                applyWb()
            }
            Mode.EV -> {
                // back to automatic exposure: shutter and ISO auto, no compensation
                Prefs.edit().putBoolean(Prefs.SHUTTER_AUTO, true).putBoolean(Prefs.ISO_AUTO, true)
                        .putBoolean(Prefs.SHUTTER_LOCK, false).putBoolean(Prefs.ISO_LOCK, false).putInt(Prefs.EV, 0).apply()
                applyExposureMode()
                a.preview.setExposure(0)
            }
            Mode.FOCUS -> {
                val on = !Prefs.bool(Prefs.FOCUS_AUTO)
                // AUTO off holds the distance autofocus found (a focus lock), not an old manual one
                val cc = a.preview.cameraController
                if (!on && cc != null && cc.captureResultHasFocusDistance())
                    Prefs.put(Prefs.FOCUS_DIST, cc.captureResultFocusDistance())
                Prefs.put(Prefs.FOCUS_AUTO, on)
                applyFocus()
            }
            else -> Unit
        }
        refresh()
        a.refreshReadouts()
        a.refreshTools()
    }

    // ------------------------------------------------------------------------------------------
    // applying values to the camera without reopening it

    /** Manual shutter: the camera's auto-exposure goes off, so ISO goes manual too (at its
     *  current value, so the picture doesn't jump). */
    private fun setManualShutter(ns: Long) {
        if (Prefs.bool(Prefs.SHUTTER_LOCK)) return
        val cc = a.preview.cameraController
        val iso = if (Prefs.bool(Prefs.ISO_AUTO) && cc != null && cc.captureResultHasIso()) cc.captureResultIso()
        else Prefs.integer(Prefs.ISO)
        Prefs.edit().putBoolean(Prefs.SHUTTER_AUTO, false).putBoolean(Prefs.ISO_AUTO, false)
                .putLong(Prefs.EXPOSURE_NS, a.clampExposure(ns)).putInt(Prefs.ISO, a.clampIso(iso)).apply()
        applyExposureMode()
    }

    private fun setManualIso(iso: Int) {
        if (Prefs.bool(Prefs.ISO_LOCK)) return
        val cc = a.preview.cameraController
        val exp = if (Prefs.bool(Prefs.SHUTTER_AUTO) && cc != null && cc.captureResultHasExposureTime()) cc.captureResultExposureTime()
        else Prefs.lng(Prefs.EXPOSURE_NS)
        Prefs.edit().putBoolean(Prefs.SHUTTER_AUTO, false).putBoolean(Prefs.ISO_AUTO, false)
                .putInt(Prefs.ISO, a.clampIso(iso)).putLong(Prefs.EXPOSURE_NS, a.clampExposure(exp)).apply()
        applyExposureMode()
    }

    fun applyExposureMode() {
        val cc = a.preview.cameraController ?: return
        if (a.autoExposure()) {
            val wasManual = cc.isManualISO
            val manualExp = if (cc.captureResultHasExposureTime()) cc.captureResultExposureTime() else -1
            val manualIso = if (cc.captureResultHasIso()) cc.captureResultIso() else -1
            cc.setManualISO(false, 0)
            if (wasManual && manualExp > 0) {
                // Some camera layers (the emulator's) keep the last manual exposure after
                // auto-exposure is switched back on. If nothing has moved after a moment,
                // reopen the camera once so auto-exposure starts fresh.
                a.ui.postDelayed({
                    val now = a.preview.cameraController
                    if (now == null || !a.autoExposure() || a.isRecording)
                        return@postDelayed
                    val stuck = now.captureResultHasExposureTime() && now.captureResultExposureTime() == manualExp &&
                            (!now.captureResultHasIso() || now.captureResultIso() == manualIso)
                    if (stuck)
                        a.preview.reopenCamera()
                }, 900)
            }
        } else {
            val iso = a.clampIso(Prefs.integer(Prefs.ISO))
            if (!cc.isManualISO) cc.setManualISO(true, iso) else cc.setISO(iso)
            cc.setExposureTime(a.clampExposure(Prefs.lng(Prefs.EXPOSURE_NS)))
        }
    }

    fun applyWb() {
        CineActivity.applyTint()
        val cc = a.preview.cameraController ?: return
        if (Prefs.bool(Prefs.WB_AUTO)) {
            cc.setWhiteBalance(CameraController.WHITE_BALANCE_DEFAULT)
        } else {
            cc.setWhiteBalance("manual")
            cc.setWhiteBalanceTemperature(Prefs.integer(Prefs.WB_K))
        }
    }

    fun applyFocus() {
        val cc = a.preview.cameraController ?: return
        if (Prefs.bool(Prefs.FOCUS_AUTO)) {
            cc.setFocusValue("focus_mode_continuous_video")
        } else {
            cc.setFocusValue("focus_mode_manual2")
            cc.setFocusDistance(Prefs.flt(Prefs.FOCUS_DIST))
        }
    }

    // ------------------------------------------------------------------------------------------
    /** LOCK / AUTO key on the panel's right edge. */
    private class SideKey(c: Context, private val icon: Int, private val text: String?) : View(c) {
        private var on = false
        private val bg = Theme.fill(Theme.PANEL_HI)
        private val fg = Theme.stroke(Theme.TEXT, 1.6f)
        private val txt = Theme.text(12f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }

        init {
            describe()
        }

        /** "Auto, on" / "Lock, off", and selected when on, for TalkBack (#253). */
        private fun describe() {
            contentDescription = (if (text != null) "Auto" else "Lock") + if (on) ", on" else ", off"
            isSelected = on
        }

        fun setOn(v: Boolean) {
            on = v
            describe()
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            bg.color = if (on) Theme.ACCENT else Theme.PANEL_HI
            c.drawRoundRect(0f, 0f, w, h, Theme.dp(8f), Theme.dp(8f), bg)
            val col = if (on) Theme.ACCENT_INK else Theme.TEXT
            if (text != null) {
                txt.color = col
                val fm = txt.fontMetrics
                c.drawText(text, w / 2, h / 2 - (fm.ascent + fm.descent) / 2, txt)
            } else {
                fg.color = col
                Icons.draw(c, if (on) Icons.LOCK else Icons.UNLOCK, w / 2, h / 2, minOf(w, h) * 0.55f, fg, turn = false)   // (#437)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP)
                performClick()
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }

    /** The panel's container: chips row (and options row) above the ruler, keys on the right. */
    private inner class Box(c: Context) : ViewGroup(c) {
        private val divider = Theme.stroke(Theme.LINE, 1f)

        init {
            setWillNotDraw(false)
        }

        override fun onMeasure(w: Int, h: Int) {
            setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
            place(true)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = place(false)

        private fun put(v: View, l: Float, t: Float, r: Float, b: Float, m: Boolean) {
            if (m)
                v.measure(MeasureSpec.makeMeasureSpec(maxOf(0, (r - l).roundToInt()), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(maxOf(0, (b - t).roundToInt()), MeasureSpec.EXACTLY))
            else
                v.layout(l.roundToInt(), t.roundToInt(), r.roundToInt(), b.roundToInt())
        }

        private fun place(m: Boolean) {
            if (landscape) {
                placeColumn(m)
                return
            }
            val w = measuredWidth.toFloat()
            val h = measuredHeight.toFloat()
            val keyW = Theme.dp(58f)
            val hasKeys = lock.visibility == VISIBLE || auto.visibility == VISIBLE
            val right = if (hasKeys) w - keyW - Theme.dp(4f) else w
            val hasRuler = ruler.visibility == VISIBLE
            val rulerH = if (hasRuler) minOf(Theme.dp(66f), h * 0.55f) else 0f
            val top = h - rulerH
            if (sub.visibility == VISIBLE) {
                put(chips, 0f, 0f, w, top / 2, m)
                put(sub, Theme.dp(8f), top / 2, w - Theme.dp(8f), top, m)
            } else {
                // chips alone (lens, stabilisation): a normal-height row, not the whole panel
                val ch = if (hasRuler) top else minOf(top, Theme.dp(78f))
                put(chips, Theme.dp(4f), (top - ch) / 2, right, (top + ch) / 2, m)
            }
            put(ruler, 0f, top, right, h, m)
            put(lock, w - keyW, Theme.dp(6f), w - Theme.dp(4f), if (top - Theme.dp(6f) > Theme.dp(30f)) top - Theme.dp(6f) else Theme.dp(46f), m)
            put(auto, w - keyW, if (hasRuler) top + Theme.dp(6f) else Theme.dp(6f), w - Theme.dp(4f), h - Theme.dp(6f), m)
        }

        /** Landscape column: LOCK / AUTO on top, then the vertical ruler with the chips beside it. */
        private fun placeColumn(m: Boolean) {
            val w = measuredWidth.toFloat()
            val h = measuredHeight.toFloat()
            val d = Theme.dp(1f)
            val hasLock = lock.visibility == VISIBLE
            val hasAuto = auto.visibility == VISIBLE
            val keysH = if (hasLock || hasAuto) 40 * d else 0f
            val top = if (keysH > 0) keysH + 6 * d else 0f
            if (hasLock && hasAuto) {
                put(auto, 4 * d, 4 * d, w / 2 - 2 * d, keysH, m)
                put(lock, w / 2 + 2 * d, 4 * d, w - 4 * d, keysH, m)
            } else {
                put(lock, w - 52 * d, 4 * d, w - 4 * d, keysH, m)
                put(auto, w - 64 * d, 4 * d, w - 4 * d, keysH, m)
            }
            // every part shown gets its own column (0.5.1: with a ruler, chips and a second row, the
            // second row was left out sideways: the timelapse and A/P/M rows never showed)
            val hasRuler = ruler.visibility == VISIBLE
            val cols = listOf(chips, sub).filter { it.visibility == VISIBLE }
            // a narrow column (the phone's left column, #481) gives the chips a little more of it
            val share = if (cols.size > 1) (if (w < 200 * d) 0.34f else 0.3f) else 0.42f
            val chipW = if (hasRuler) minOf(w * share, 80 * d) else w / maxOf(1, cols.size)
            var x = if (hasRuler) w - chipW * cols.size else 0f
            // the ruler (and its value box) inset by the popover's padding from its left edge (1.4.2, #550: flush on it)
            if (hasRuler) put(ruler, RULER_INSET_DP * d, top, x, h, m) else put(ruler, 0f, 0f, 0f, 0f, m)
            for (c in listOf(chips, sub)) {
                if (c.visibility != VISIBLE) {
                    put(c, 0f, 0f, 0f, 0f, m)
                    continue
                }
                put(c, x, top, x + chipW, h, m)
                x += chipW
            }
        }

        override fun onDraw(c: Canvas) {
            // the popover's edge is its rounded outline only (1.4.2, #547: a straight line was also drawn along the top,
            // past the rounded corners)
            if (!landscape) {
                if (ruler.visibility == VISIBLE)
                    c.drawLine(0f, ruler.top.toFloat(), ruler.right.toFloat(), ruler.top.toFloat(), divider)
            }
        }
    }

    /** A monitoring tool's options: labels, stored values and the setting they go to. */
    private class ToolOptions(val key: String, val labels: Array<String>, val values: Array<String>) {
        val isInt get() = key == Prefs.T_SAFE_PCT || key == Prefs.T_ZEBRA_PCT
    }

    companion object {
        /** The sideways ruler's inset from the popover's left edge, dp (1.4.2, #550): LayoutRules.popoverSize's padding. */
        const val RULER_INSET_DP = 8f

        /** What the stabiliser popover says when the lens can't stabilise video (1.4.1, #544). */
        const val STAB_NONE = "This lens has no video stabilisation: On is off"

        /** The popover's backing: nearly opaque (1.4.1, #539). */
        const val POPOVER_ALPHA = 0xF2 shl 24

        const val LUT_PAGE = 4
        const val LUT_PREV = "<prev>"
        const val LUT_NEXT = "<next>"

        /** The ids shown on look page [page] of [all]: up to [LUT_PAGE] looks, with ‹ before them
         *  when there is a page before and › after them when there is one after. Pure. */
        fun lutPageIds(all: List<String>, page: Int): List<String> {
            val from = page * LUT_PAGE
            val shown = all.drop(from).take(LUT_PAGE)
            return (if (from > 0) listOf(LUT_PREV) else emptyList()) + shown +
                    (if (from + LUT_PAGE < all.size) listOf(LUT_NEXT) else emptyList())
        }

        /** A resolution's short name: 4K, 1080p, 720p..., or the size itself. Pure. */
        fun resolutionName(long: Int, short: Int): String = when {
            long >= 3840 && short >= 2160 -> if (long > 3840) "${long}x$short" else "4K"
            long == 1920 && short == 1080 -> "1080p"
            long == 1280 && short == 720 -> "720p"
            long == 2560 && short == 1440 -> "1440p"
            else -> "${short}p"
        }

        /** The rates to offer (B6): the camera's own list while it is open; while it reopens (no
         *  camera for a moment), the list it gave for the same lens, else the safe list. Pure. */
        fun fpsWhileReopening(seen: List<Int>?, sameLens: Boolean, open: Boolean, now: List<Int>): List<Int> =
                if (open || !sameLens || seen == null) now else seen

        /** The LUT tool's "Look in proxy" chip, after the three mode chips (#212). */
        private const val PROXY_LOOK_CHIP = 3

        val SHUTTER_DEN = longArrayOf(2, 4, 8, 15, 24, 25, 30, 48, 50, 60, 96, 100, 120, 125, 250, 500, 1000, 2000, 4000, 8000, 16000)
        /** The Photo mode's shutter speeds, longest first: 30 s to 1/16000 (#273). */
        val PHOTO_SHUTTER_NS = longArrayOf(30_000_000_000, 15_000_000_000, 8_000_000_000, 4_000_000_000, 2_000_000_000, 1_000_000_000) +
                longArrayOf(2, 4, 8, 15, 30, 60, 125, 250, 500, 1000, 2000, 4000, 8000, 16000).map { 1_000_000_000L / it }.toLongArray()
        val ANGLES = doubleArrayOf(360.0, 270.0, 180.0, 172.8, 144.0, 90.0, 45.0, 22.5, 11.25)
        val ISO_STOPS = intArrayOf(25, 32, 40, 50, 64, 80, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800)
        val ISO_PRESETS = intArrayOf(100, 200, 400, 800, 1600, 3200, 6400)
        val WB_PRESETS = intArrayOf(3200, 4000, 5600, 6500, 7500)
        val WB_PRESET_NAMES = arrayOf("Tungsten", "Fluoro", "Daylight", "Cloudy", "Shade")
        // the level (0.5.1): a quick on/off here, its style in the second row
        val TOOL_KEYS = arrayOf(Prefs.T_FALSE, Prefs.T_SAFE, Prefs.T_GUIDES, Prefs.T_GRID, Prefs.T_PEAK, Prefs.T_ZEBRA, Prefs.LEVEL_ON)
        val TOOL_ICONS = intArrayOf(Icons.FALSE_COLOR, Icons.SAFE, Icons.GUIDES, Icons.GRID, Icons.PEAK, Icons.ZEBRA, Icons.LEVEL)
        val TOOL_DESCRIPTIONS = arrayOf("False colour", "Safe area", "Frame guides", "Grid", "Focus assist", "Zebra", "Level")

        /** The ruler's name for TalkBack (#242). */
        private fun rulerName(m: Mode) = when (m) {
            Mode.LENS -> "Lens"
            Mode.FPS -> "Frame rate"
            Mode.SHUTTER -> "Shutter"
            Mode.IRIS -> "Iris"
            Mode.ISO -> "ISO"
            Mode.WB -> "White balance"
            Mode.TINT -> "Tint"
            Mode.ZOOM -> "Zoom"
            Mode.STAB -> "Stabilisation"
            Mode.EV -> "Exposure"
            Mode.FOCUS -> "Focus"
            Mode.TOOLS -> "Tools"
            Mode.LUT -> "LUT"
            Mode.DRIVE -> "Drive"
            Mode.FORMAT -> "Format"
            Mode.TIMER -> "Self-timer"
            Mode.NONE -> ""
        }

        /** By tool, in TOOL_KEYS order; false colour has no options. */
        private val TOOL_OPTIONS = arrayOf(
                null,
                ToolOptions(Prefs.T_SAFE_PCT, arrayOf("80%", "85%", "90%", "95%"), arrayOf("80", "85", "90", "95")),
                // 0.5.0: 16:9 and 3:2 frames too (the person's other app's frame shapes)
                ToolOptions(Prefs.T_GUIDE_RATIO, arrayOf("2.39:1", "1.85:1", "16:9", "3:2", "4:3", "1:1", "9:16", "Custom"),
                        arrayOf("2.39", "1.85", "1.778", "1.5", "1.333", "1.0", "0.5625", "custom")),
                ToolOptions(Prefs.T_GRID_KIND, arrayOf("Thirds", "4x4", "Golden", "Diagonal", "Cross", "Dot"),
                        arrayOf("thirds", "quarters", "golden", "diagonal", "cross", "dot")),
                ToolOptions(Prefs.PEAK_COLOR, arrayOf("White", "Red", "Green", "Blue", "Yellow", "Cyan", "Magenta", "Orange", "Accent", "Black"),
                        arrayOf("white", "red", "green", "blue", "yellow", "cyan", "magenta", "orange", "amber", "black")),
                ToolOptions(Prefs.T_ZEBRA_PCT, arrayOf("75%", "80%", "85%", "90%", "95%", "100%"), arrayOf("75", "80", "85", "90", "95", "100")),
                ToolOptions(Prefs.LEVEL_STYLE, Level.Style.entries.drop(1).map { it.title }.toTypedArray(), Level.Style.entries.drop(1).map { it.key }.toTypedArray()),
        )
    }
}
