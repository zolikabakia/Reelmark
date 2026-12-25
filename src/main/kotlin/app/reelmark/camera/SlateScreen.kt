package app.reelmark.camera

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import app.reelmark.camera.ui.Icons
import app.reelmark.camera.ui.ItemNodes
import org.json.JSONObject
import java.util.Locale
import kotlin.math.abs

/** The slate: notes that go with the next clip (or the one just shot).
 *  Page 1: lens, reel / scene / take with -/+ steppers, interior or exterior, day or night, and a
 *  key that marks the last clip as a good take. Page 2: project, director, camera letter, operator.
 *  The take number goes up by one after every take. Swipe sideways or tap the dots for pages.
 */
internal class SlateScreen(private val a: CineActivity) {
    private val card = Card(a).apply { visibility = View.GONE }
    var isShowing = false
        private set
    private var landscape = false

    fun view(): View = card

    fun setLandscape(l: Boolean) {
        landscape = l
        card.invalidate()
    }

    fun show() {
        isShowing = true
        card.page = 0
        card.visibility = View.VISIBLE
        card.bringToFront()
        a.tabs.bringToFront()
        card.invalidate()
        card.changedNodes()
        hideBehind(true)
    }

    /** Test hook (#250): TalkBack's click on the first node named [prefix]; its name, or null. */
    fun clickNodeForTest(prefix: String, suffix: String = ""): String? = card.clickNodeForTest(prefix, suffix)

    /** The camera controls under the card are hidden from TalkBack while it is open (#250). */
    private fun hideBehind(@Suppress("UNUSED_PARAMETER") hide: Boolean) = a.refreshAccessibilityCover()

    fun hide() {
        isShowing = false
        card.visibility = View.GONE
        hideBehind(false)
    }

    /** The slate card, drawn as tiles; taps are routed by tile. */
    private inner class Card(c: Context) : View(c) {
        var page = 0
        private val bg = Theme.fill(Theme.BG)
        private val tile = Theme.fill(Theme.PANEL)
        private val tileOn = Theme.fill(Theme.PANEL_HI)
        private val bar = Theme.fill(Theme.ACCENT)
        private val cap = Theme.text(11f, Theme.TEXT_DIM, Theme.BOLD)
        private val v = Theme.text(18f, Theme.TEXT, Theme.BOLD)
        private val numP = Theme.text(44f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val mid = Theme.text(16f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val icon = Theme.stroke(Theme.TEXT_DIM, 1.8f)
        private val dot = Theme.fill(Theme.TEXT_DIM)
        private val r = RectF()
        private var downX = 0f
        // tile rectangles of the current layout
        private val close = RectF()
        private val target = RectF()
        private val lens = RectF()
        private val reel = RectF()
        private val scene = RectF()
        private val take = RectF()
        private val inte = RectF()
        private val exte = RectF()
        private val day = RectF()
        private val night = RectF()
        private val good = RectF()
        private val dots = RectF()
        private val project = RectF()
        private val camera = RectF()
        private val director = RectF()
        private val operator = RectF()

        init {
            isClickable = true
        }

        /** One tappable place on the card: its rectangle, TalkBack's name for it, whether it is
         *  selected, and what a tap does (#250). Taps and TalkBack go through the same list. */
        private inner class Spot(val box: () -> RectF, val half: Int, val label: () -> String,
                                 val selected: () -> Boolean = { false }, val clickable: Boolean = true, val run: () -> Unit = {}) {
            /** The spot's rectangle ([half]: 0 whole, -1 left half, 1 right half of [box]). */
            fun rect(out: RectF): RectF {
                val b = box()
                when (half) {
                    -1 -> out.set(b.left, b.top, b.centerX(), b.bottom)
                    1 -> out.set(b.centerX(), b.top, b.right, b.bottom)
                    else -> out.set(b)
                }
                return out
            }
        }

        private fun stepperSpots(box: () -> RectF, name: String, key: String) = listOf(
                Spot(box, -1, { "$name ${num(key)}, decrease" }, run = { step(key, -1) }),
                Spot(box, 1, { "$name ${num(key)}, increase" }, run = { step(key, 1) }))

        private val common = listOf(
                Spot({ close }, 0, { "Close slate" }, run = { hide() }),
                Spot({ dots }, 0, { if (page == 0) "Page 1 of 2, show page 2" else "Page 2 of 2, show page 1" }, run = { page = 1 - page }))

        private val page0: List<Spot> = listOf(
                Spot({ target }, 0, { "Slate for, " + if (ClipNotes.lastMode()) "last clip" else "next clip" }, run = {
                    // "last clip" only exists once a clip has been shot
                    if (ClipNotes.lastClip() != null) ClipNotes.setLastMode(!ClipNotes.lastMode())
                    else a.showToast("No clip yet: the slate is for the next clip")
                }),
                Spot({ lens }, 0, { "Lens, " + (a.currentLens?.let { it.describe() + " f" + it.focalMm + "mm" } ?: "none") }, clickable = false)) +
                stepperSpots({ reel }, "Reel", Prefs.S_REEL) + stepperSpots({ scene }, "Scene", Prefs.S_SCENE) +
                stepperSpots({ take }, "Take", Prefs.S_TAKE) + listOf(
                Spot({ inte }, 0, { "Interior" }, { flag(Prefs.S_INTERIOR) }, run = { setFlag(Prefs.S_INTERIOR, true) }),
                Spot({ exte }, 0, { "Exterior" }, { !flag(Prefs.S_INTERIOR) }, run = { setFlag(Prefs.S_INTERIOR, false) }),
                Spot({ day }, 0, { "Day" }, { flag(Prefs.S_DAY) }, run = { setFlag(Prefs.S_DAY, true) }),
                Spot({ night }, 0, { "Night" }, { !flag(Prefs.S_DAY) }, run = { setFlag(Prefs.S_DAY, false) }),
                Spot({ good }, 0, { goodLabel() }, { ClipNotes.lastClip()?.let { ClipNotes.isGood(it) } == true },
                        run = { ClipNotes.lastClip()?.let { setGood(it, !ClipNotes.isGood(it)) } }))

        private val page1: List<Spot> = listOf(
                Spot({ project }, 0, { "Project, " + text(Prefs.S_PROJECT).ifEmpty { "not set" } }, run = { askText("Project", Prefs.S_PROJECT) }),
                Spot({ director }, 0, { "Director, " + text(Prefs.S_DIRECTOR).ifEmpty { "not set" } }, run = { askText("Director", Prefs.S_DIRECTOR) }),
                Spot({ camera }, 0, { "Camera letter, " + text(Prefs.S_CAMERA) + ", next letter" }, run = {
                    val ch = text(Prefs.S_CAMERA).firstOrNull() ?: 'A'
                    setText(Prefs.S_CAMERA, (if (ch >= 'Z') 'A' else ch + 1).toString())
                }),
                Spot({ operator }, 0, { "Camera operator, " + text(Prefs.S_OPERATOR).ifEmpty { "not set" } }, run = { askText("Camera operator", Prefs.S_OPERATOR) }))

        /** The spots of the page shown now. */
        private fun spots(): List<Spot> = common + if (page == 0) page0 else page1

        private fun goodLabel(): String {
            val last = ClipNotes.lastClip()
            return when {
                last == null -> "No clip yet"
                ClipNotes.isGood(last) -> "Last clip marked good ✓"
                else -> "Mark last clip as good take"
            }
        }

        private val spotRect = RectF()

        // TalkBack: one node per spot of the page shown, in the card's own words (#250)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = spots().size
            override fun bounds(i: Int, out: Rect) {
                layoutTiles()
                spots()[i].rect(spotRect).round(out)
            }
            override fun label(i: Int) = spots()[i].label()
            override fun selected(i: Int) = spots()[i].selected()
            override fun clickable(i: Int) = spots()[i].clickable
            override fun click(i: Int) {
                spots()[i].run()
                invalidate()
                changedNodes()
            }
        })

        override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        fun changedNodes() {
            nodes.changed()
        }

        /** Test hook (#250): the click TalkBack makes on the first node named [prefix]. */
        fun clickNodeForTest(prefix: String, suffix: String): String? = nodes.clickForTest(prefix, suffix)

        private fun layoutTiles() {
            val w = width.toFloat()
            val h = height.toFloat()
            val d = Theme.dp(1f)
            val pad = 12 * d
            val gap = 3 * d
            val l = pad
            val t = 48 * d
            val rr = w - pad
            val b = h - 40 * d
            close.set(w - 52 * d, 4 * d, w - 4 * d, 44 * d)
            dots.set(w / 2 - 30 * d, h - 34 * d, w / 2 + 30 * d, h - 8 * d)
            if (landscape) {
                val half = (rr - l - gap) / 2
                val rowH = (b - t - 2 * gap) / 3
                target.set(l, t, l + half, t + rowH * 0.5f - gap / 2)
                lens.set(l, t + rowH * 0.5f + gap / 2, l + half, t + rowH)
                val third = (half - 2 * gap) / 3
                reel.set(l, t + rowH + gap, l + third, b - rowH - gap)
                scene.set(l + third + gap, reel.top, l + 2 * third + gap, reel.bottom)
                take.set(l + 2 * (third + gap), reel.top, l + half, reel.bottom)
                good.set(l, b - rowH, l + half, b)
                val x2 = l + half + gap
                val q = (rr - x2 - gap) / 2
                inte.set(x2, t, x2 + q, t + rowH * 1.5f - gap / 2)
                exte.set(x2 + q + gap, t, rr, inte.bottom)
                day.set(x2, inte.bottom + gap, x2 + q, b)
                night.set(x2 + q + gap, day.top, rr, b)
            } else {
                val rowH = (b - t - 5 * gap) / 6.4f
                target.set(l, t, rr, t + rowH * 0.8f)
                lens.set(l, target.bottom + gap, rr, target.bottom + gap + rowH * 0.8f)
                val half = (rr - l - gap) / 2
                reel.set(l, lens.bottom + gap, l + half, lens.bottom + gap + rowH * 1.4f)
                scene.set(l + half + gap, reel.top, rr, reel.bottom)
                take.set(l, reel.bottom + gap, l + half, reel.bottom + gap + rowH * 1.4f)
                val q = (half - gap) / 2
                inte.set(l + half + gap, take.top, l + half + gap + q, take.top + (take.height() - gap) / 2)
                exte.set(inte.right + gap, take.top, rr, inte.bottom)
                day.set(inte.left, inte.bottom + gap, inte.right, take.bottom)
                night.set(exte.left, day.top, rr, take.bottom)
                good.set(l, take.bottom + gap, rr, b)
            }
            // page 2: production details in a 2 x 2 grid
            val half2 = (rr - l - gap) / 2
            val rowH2 = minOf((b - t - gap) / 2, Theme.dp(150f))
            project.set(l, t, l + half2, t + rowH2)
            director.set(l + half2 + gap, t, rr, t + rowH2)
            camera.set(l, t + rowH2 + gap, l + half2, t + 2 * rowH2 + gap)
            operator.set(l + half2 + gap, camera.top, rr, camera.bottom)
        }

        override fun onDraw(c: Canvas) {
            layoutTiles()
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
            Icons.draw(c, Icons.CLOSE, close.centerX(), close.centerY(), Theme.dp(22f), icon, turn = false)   // the Slate doesn't turn (#437)
            if (page == 0) {
                drawField(c, target, "SLATE FOR", if (ClipNotes.lastMode()) "Last clip" else "Next clip")   // (#79)
                val l = a.currentLens
                drawField(c, lens, "LENS", if (l != null) l.describe() + "  f" + l.focalMm + "mm" else "--")
                drawStepper(c, reel, "REEL", num(Prefs.S_REEL))
                drawStepper(c, scene, "SCENE", num(Prefs.S_SCENE))
                drawStepper(c, take, "TAKE", num(Prefs.S_TAKE))
                val inside = flag(Prefs.S_INTERIOR)
                val dy = flag(Prefs.S_DAY)
                drawToggle(c, inte, "Interior", inside)
                drawToggle(c, exte, "Exterior", !inside)
                drawToggle(c, day, "Day", dy)
                drawToggle(c, night, "Night", !dy)
                val last = ClipNotes.lastClip()
                val isGood = last != null && ClipNotes.isGood(last)
                drawToggle(c, good, goodLabel(), isGood)
            } else {
                drawField(c, project, "PROJECT", orDash(text(Prefs.S_PROJECT)))
                drawField(c, director, "DIRECTOR", orDash(text(Prefs.S_DIRECTOR)))
                drawField(c, camera, "CAMERA  (tap for next letter)", text(Prefs.S_CAMERA))
                drawField(c, operator, "OPERATOR", orDash(text(Prefs.S_OPERATOR)))
            }
            for (i in 0..1) {
                dot.color = if (i == page) Theme.ACCENT else Theme.TEXT_OFF
                c.drawCircle(dots.centerX() + (i - 0.5f) * Theme.dp(18f), dots.centerY(), Theme.dp(4f), dot)
            }
        }

        private fun orDash(s: String) = s.ifEmpty { "Tap to enter" }

        private fun drawField(c: Canvas, rr: RectF, caption: String, value: String) {
            c.drawRoundRect(rr, Theme.dp(8f), Theme.dp(8f), tile)
            c.drawText(caption, rr.left + Theme.dp(12f), rr.top + Theme.dp(20f), cap)
            val max = rr.width() - Theme.dp(24f)
            var s = value
            while (v.measureText(s) > max && s.length > 3) s = s.dropLast(1)
            c.drawText(s, rr.left + Theme.dp(12f), rr.bottom - Theme.dp(12f), v)
        }

        private fun drawStepper(c: Canvas, rr: RectF, caption: String, value: Int) {
            c.drawRoundRect(rr, Theme.dp(8f), Theme.dp(8f), tile)
            c.drawText(caption, rr.left + Theme.dp(12f), rr.top + Theme.dp(20f), cap)
            val cy = rr.centerY() + Theme.dp(8f)
            numP.textSize = minOf(Theme.dp(44f), rr.height() * 0.45f)
            val fm = numP.fontMetrics
            c.drawText(value.toString(), rr.centerX(), cy - (fm.ascent + fm.descent) / 2, numP)
            val s = minOf(Theme.dp(24f), rr.width() * 0.16f)
            Icons.draw(c, Icons.LEFT, rr.left + s, cy, s, icon, turn = false)
            Icons.draw(c, Icons.RIGHT, rr.right - s, cy, s, icon, turn = false)
        }

        private fun drawToggle(c: Canvas, rr: RectF, label: String, on: Boolean) {
            c.drawRoundRect(rr, Theme.dp(8f), Theme.dp(8f), if (on) tileOn else tile)
            if (on) {
                r.set(rr.left + Theme.dp(10f), rr.bottom - Theme.dp(5f), rr.right - Theme.dp(10f), rr.bottom - Theme.dp(2f))
                c.drawRect(r, bar)
            }
            mid.color = if (on) Theme.TEXT else Theme.TEXT_DIM
            val max = rr.width() - Theme.dp(8f)
            mid.textSize = Theme.dp(16f)
            if (mid.measureText(label) > max) mid.textSize = Theme.dp(16f) * max / mid.measureText(label)
            val fm = mid.fontMetrics
            c.drawText(label, rr.centerX(), rr.centerY() - (fm.ascent + fm.descent) / 2, mid)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) {
                downX = e.x
                return true
            }
            if (e.actionMasked != MotionEvent.ACTION_UP)
                return true
            val x = e.x
            val y = e.y
            if (abs(x - downX) > Theme.dp(60f)) {
                page = if (x < downX) 1 else 0
                invalidate()
                return true
            }
            // the spot under the finger, the same list TalkBack's nodes use (#250); a stepper's left
            // half decreases, its right half increases
            spots().firstOrNull { it.rect(spotRect).contains(x, y) }?.takeIf { it.clickable }?.run?.invoke()
            invalidate()
            changedNodes()
            return true
        }

        private fun step(key: String, d: Int) = setNum(key, (num(key) + d).coerceIn(1, 999))

        private fun askText(title: String, key: String) {
            val et = EditText(a).apply {
                setText(text(key))
                isSingleLine = true
            }
            AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                    .setTitle(title).setView(et)
                    .setPositiveButton("OK") { _, _ ->
                        setText(key, et.text.toString().trim())
                        invalidate()
                        changedNodes()
                    }
                    .setNegativeButton("Cancel", null).showThemed()
        }
    }

    companion object {
        /** The slate as it is now: taken at the record press, so every file of the take gets the
         *  same notes, whatever is dialled in while recording (#106). */
        fun snapshot(): JSONObject = JSONObject().apply {
            put("reel", Prefs.integer(Prefs.S_REEL))
            put("scene", Prefs.integer(Prefs.S_SCENE))
            put("take", Prefs.integer(Prefs.S_TAKE))
            put("int", Prefs.bool(Prefs.S_INTERIOR))
            put("day", Prefs.bool(Prefs.S_DAY))
            put("project", Prefs.str(Prefs.S_PROJECT))
            put("director", Prefs.str(Prefs.S_DIRECTOR))
            put("camera", Prefs.str(Prefs.S_CAMERA))
            put("operator", Prefs.str(Prefs.S_OPERATOR))
            put("good", false)
        }

        /** Store the press-time slate with one finished file of a take (and remember it as the
         *  last clip). [firstOfTake] is false for the second and later parts of a take that rolled
         *  over (#106, #121). */
        fun rememberClip(id: String, slate: JSONObject, firstOfTake: Boolean) {
            try {
                ClipNotes.rememberPart(id, JSONObject(slate.toString()), firstOfTake)   // each file its own copy
            } catch (_: Exception) {
                // slate notes are a convenience; a clip is never lost because of them
            }
        }

        fun clipInfo(id: String?): JSONObject? = ClipNotes.get(id)

        /** The slate's good-take mark: for the whole take (every rolled-over part, #121). */
        fun setGood(id: String, good: Boolean) = ClipNotes.setTake(id, "good", good)

        /** Slate field names in the stored notes, by preference key. */
        private fun field(key: String) = when (key) {
            Prefs.S_REEL -> "reel"
            Prefs.S_SCENE -> "scene"
            Prefs.S_TAKE -> "take"
            Prefs.S_INTERIOR -> "int"
            Prefs.S_PROJECT -> "project"
            Prefs.S_DIRECTOR -> "director"
            Prefs.S_CAMERA -> "camera"
            Prefs.S_OPERATOR -> "operator"
            else -> "day"
        }

        /** "Last clip" mode edits the notes stored with the clip just shot; otherwise the next
         *  clip's. With no clip yet, there is no last clip and the slate edits the next one. */
        private fun lastClipTarget(): String? = if (ClipNotes.lastMode()) ClipNotes.lastClip() else null

        private fun lastNotes(): JSONObject? = lastClipTarget()?.let { clipInfo(it) }

        fun num(key: String): Int = lastNotes()?.optInt(field(key), Prefs.integer(key)) ?: Prefs.integer(key)

        fun flag(key: String): Boolean = lastNotes()?.optBoolean(field(key), Prefs.bool(key)) ?: Prefs.bool(key)

        /** Page 2's text fields, routed like the others (#51). */
        fun text(key: String): String = lastNotes()?.optString(field(key), Prefs.str(key)) ?: Prefs.str(key)

        // In 'Last clip' mode an edit goes to every file of the last take (#121), never to the
        // settings for the next clip (#18, #51).
        fun setNum(key: String, v: Int) {
            val last = lastClipTarget()
            if (last != null) ClipNotes.setTake(last, field(key), v) else Prefs.put(key, v)
        }

        fun setFlag(key: String, v: Boolean) {
            val last = lastClipTarget()
            if (last != null) ClipNotes.setTake(last, field(key), v) else Prefs.put(key, v)
        }

        fun setText(key: String, v: String) {
            val last = lastClipTarget()
            if (last != null) ClipNotes.setTake(last, field(key), v) else Prefs.put(key, v)
        }

        /** The take's colour: the LUT and how it was used, the proxy's look included ("Clip: RM
         *  Log; proxy: look RM Rich"); "" for none (#150-#153, #212). */
        fun colourNote(s: JSONObject?): String = s?.optString("colour_note").orEmpty()

        fun describeClip(s: JSONObject?): String {
            if (s == null) return ""
            var names = ""
            if (s.optString("director").isNotEmpty()) names += "  Dir " + s.optString("director")
            if (s.optString("operator").isNotEmpty()) names += "  Op " + s.optString("operator")
            // the clip's colour is a line of its own now (colourNote, #212)
            return String.format(Locale.US, "R%d S%d T%d  %s %s", s.optInt("reel"), s.optInt("scene"), s.optInt("take"),
                    if (s.optBoolean("int")) "INT" else "EXT", if (s.optBoolean("day")) "DAY" else "NIGHT") + names
        }
    }
}
