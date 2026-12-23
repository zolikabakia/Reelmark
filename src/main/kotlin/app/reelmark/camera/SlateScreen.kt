package app.reelmark.camera

import android.app.AlertDialog
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import android.widget.EditText
import app.reelmark.camera.ui.Icons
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
    }

    fun hide() {
        isShowing = false
        card.visibility = View.GONE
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
            Icons.draw(c, Icons.CLOSE, close.centerX(), close.centerY(), Theme.dp(22f), icon)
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
                drawToggle(c, good, when {
                    last == null -> "No clip yet"
                    isGood -> "Last clip marked good ✓"
                    else -> "Mark last clip as good take"
                }, isGood)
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
            Icons.draw(c, Icons.LEFT, rr.left + s, cy, s, icon)
            Icons.draw(c, Icons.RIGHT, rr.right - s, cy, s, icon)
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
            if (close.contains(x, y)) {
                hide()
                return true
            }
            when {
                dots.contains(x, y) -> page = 1 - page
                page == 0 -> when {
                    // "last clip" only exists once a clip has been shot
                    target.contains(x, y) -> if (ClipNotes.lastClip() != null) ClipNotes.setLastMode(!ClipNotes.lastMode())
                    else a.showToast("No clip yet: the slate is for the next clip")
                    reel.contains(x, y) -> step(Prefs.S_REEL, if (x < reel.centerX()) -1 else 1)
                    scene.contains(x, y) -> step(Prefs.S_SCENE, if (x < scene.centerX()) -1 else 1)
                    take.contains(x, y) -> step(Prefs.S_TAKE, if (x < take.centerX()) -1 else 1)
                    inte.contains(x, y) -> setFlag(Prefs.S_INTERIOR, true)
                    exte.contains(x, y) -> setFlag(Prefs.S_INTERIOR, false)
                    day.contains(x, y) -> setFlag(Prefs.S_DAY, true)
                    night.contains(x, y) -> setFlag(Prefs.S_DAY, false)
                    good.contains(x, y) -> ClipNotes.lastClip()?.let { setGood(it, !ClipNotes.isGood(it)) }
                }
                project.contains(x, y) -> askText("Project", Prefs.S_PROJECT)
                director.contains(x, y) -> askText("Director", Prefs.S_DIRECTOR)
                operator.contains(x, y) -> askText("Camera operator", Prefs.S_OPERATOR)
                camera.contains(x, y) -> {
                    val ch = text(Prefs.S_CAMERA).firstOrNull() ?: 'A'
                    setText(Prefs.S_CAMERA, (if (ch >= 'Z') 'A' else ch + 1).toString())
                }
            }
            invalidate()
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
                    }
                    .setNegativeButton("Cancel", null).show()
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
