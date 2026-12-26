package app.reelmark.camera.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import app.reelmark.camera.Theme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The camera screen's small canvas-drawn parts. Each is a plain View that redraws only when its
 *  data changes, so the screen stays smooth while the preview runs.
 */
object Hud {
    /** Tap handler shared by the clickable parts: [index] is the item tapped. */
    fun interface OnItem {
        fun onItem(v: View, index: Int)
    }

    /** Whether the finger is inside [this] view (the bars act only on a lift inside, #245). */
    private fun View.inside(e: MotionEvent) = e.x >= 0 && e.y >= 0 && e.x < width && e.y < height

    private fun baseline(p: Paint, cy: Float): Float {
        val fm = p.fontMetrics
        return cy - (fm.ascent + fm.descent) / 2
    }

    // ------------------------------------------------------------------------------------------
    /** HH:MM:SS:FF timecode, red while recording. */
    /** A plain backing for a group of controls (1.2.0, #479): graphite beside the picture, a
     *  translucent dark one where the controls lie over it (fill), so text reads on any scene. */
    class Backing(c: Context) : View(c) {
        private val p = Theme.fill(Theme.PANEL)
        private val r = RectF()
        private var radius = 0f

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun set(color: Int, radiusDp: Float) {
            val rad = Theme.dp(radiusDp)
            if (p.color != color || radius != rad) {
                p.color = color
                radius = rad
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, radius, radius, p)
        }
    }

    /** The zoom while it changes (1.4.4, #563): its value on a dark pill, a HUD view of its own at the screen's own scale
     *  (1.4.3 drew it into the camera picture's overlay). Shown and hidden by its alpha and set by invalidating only, so a
     *  pinch never asks for a new layout. */
    class ZoomPill(c: Context) : View(c) {
        private val bg = Theme.fill(0xC8000000.toInt())
        private val p = Theme.text(20f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val r = RectF()
        private var text = ""

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            alpha = 0f
        }

        fun set(t: String) {
            if (t != text) {
                text = t
                invalidate()
            }
        }

        /** Its size (px): wide enough for "10.0x" at 20 dp, and [app.reelmark.camera.LayoutRules.zoomPillSize] tall. */
        fun size(): FloatArray {
            p.textSize = Theme.dp(20f)
            return app.reelmark.camera.LayoutRules.zoomPillSize(p.measureText("10.0x"), p.textSize, Theme.dp(1f))
        }

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, height / 2f, height / 2f, bg)
            p.textSize = Theme.dp(20f)
            c.drawText(text, width / 2f, baseline(p, height / 2f), p)
        }
    }

    class Timecode(c: Context) : View(c) {
        private val p = Theme.text(38f, Theme.TEXT, Theme.MONO).apply {
            textAlign = Paint.Align.CENTER
            letterSpacing = 0.02f
        }
        private var text = "00:00:00:00"
        private var rec = false
        private var scale = 1f

        fun set(ms: Long, fps: Int, recording: Boolean) {
            val rate = maxOf(1, fps)
            val totalFrames = ms * rate / 1000
            val t = String.format(Locale.US, "%02d:%02d:%02d:%02d", totalFrames / rate / 3600, (totalFrames / rate / 60) % 60,
                    (totalFrames / rate) % 60, totalFrames % rate)
            if (t != text || rec != recording) {
                text = t
                rec = recording
                invalidate()
            }
        }

        fun setTextScale(s: Float) {
            scale = s
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            // never taller than its box (1.2.0, #479: the timecode is a row of the left column sideways)
            p.textSize = minOf(Theme.dp(38f) * scale, height * 0.85f)
            val max = width * 0.94f
            val w = p.measureText(text)
            if (w > max)
                p.textSize = p.textSize * max / w
            p.color = if (rec) Theme.REC else Theme.TEXT
            c.drawText(text, width / 2f, baseline(p, height / 2f), p)
        }
    }

    // ------------------------------------------------------------------------------------------
    /** RGB histogram of the preview, with a small clipping bar on the right. */
    class Histogram(c: Context) : View(c) {
        private var data: IntArray? = null
        private val bg = Theme.fill(Theme.PANEL)
        private val frame = Theme.stroke(Theme.LINE, 1f)
        private val ch = arrayOf(Theme.fill(0xC0E84A3C.toInt()), Theme.fill(0xC05BD06A.toInt()), Theme.fill(0xC04C8DF0.toInt()), Theme.fill(0xC0F4F1EC.toInt()))
        private val path = Path()
        private val r = RectF()

        fun setCard(card: Boolean) {
            bg.color = if (card) Theme.PANEL else Theme.SCRIM
            invalidate()
        }

        fun set(histogram: IntArray?) {
            data = histogram
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val pad = Theme.dp(6f)
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, Theme.dp(6f), Theme.dp(6f), bg)
            val bar = Theme.dp(6f)
            val l = pad
            val t = pad
            val rr = width - pad - bar - Theme.dp(4f)
            val b = height - pad
            c.drawRect(l, t, rr, b, frame)
            c.drawRect(rr + Theme.dp(4f), t, width - pad, b, frame)
            val d = data
            if (d == null || d.size < 256)
                return
            val channels = d.size / 256
            val max = maxOf(1, d.maxOrNull() ?: 1)
            // Settings > Histogram (B13): colour (filled channels), brightness (one), or outlines
            val style = app.reelmark.camera.Prefs.str(app.reelmark.camera.Prefs.HISTO_STYLE)
            if (style == "luma" && channels >= 3) {
                path.reset()
                path.moveTo(l, b)
                var lmax = 1
                for (i in 0 until 256) lmax = maxOf(lmax, (d[i] + d[256 + i] + d[512 + i]) / 3)
                for (i in 0 until 256) {
                    val v = (d[i] + d[256 + i] + d[512 + i]) / 3
                    path.lineTo(l + (rr - l) * i / 255f, b - (b - t) * sqrt(v / lmax.toDouble()).toFloat())
                }
                path.lineTo(rr, b)
                path.close()
                c.drawPath(path, ch[3])
                return
            }
            for (p in ch) p.style = if (style == "outline") Paint.Style.STROKE else Paint.Style.FILL
            var clip = 0L
            var total = 0L
            for (k in 0 until channels) {
                path.reset()
                path.moveTo(l, b)
                for (i in 0 until 256) {
                    val v = d[k * 256 + i]
                    path.lineTo(l + (rr - l) * i / 255f, b - (b - t) * sqrt(v / max.toDouble()).toFloat())
                    total += v
                    if (i >= 250)
                        clip += v
                }
                path.lineTo(rr, b)
                path.close()
                c.drawPath(path, ch[if (channels == 1) 3 else minOf(k, 2)])
            }
            val frac = if (total == 0L) 0f else minOf(1f, clip * 20f / total)
            c.drawRect(rr + Theme.dp(5f), b - (b - t) * maxOf(0.08f, frac), width - pad - Theme.dp(1f), b, if (frac > 0.3f) ch[0] else ch[1])
        }
    }

    // ------------------------------------------------------------------------------------------
    /** Two-channel audio level meter on a dBFS scale with a reference mark. */
    class Meters(c: Context) : View(c) {
        private val level = floatArrayOf(-90f, -90f)
        private val peak = floatArrayOf(-90f, -90f)
        private val peakAt = LongArray(2)
        private val bg = Theme.fill(Theme.PANEL)
        private val seg = Paint()
        private val dim = Theme.fill(0xFF2C2925.toInt())
        private val txt = Theme.text(9.5f, Theme.TEXT_DIM, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val num = Theme.text(10f, Theme.TEXT, Theme.BOLD)
        private val peakP = Theme.fill(Theme.TEXT)
        private val r = RectF()
        private var shader: Shader? = null
        private var shaderW = 0f
        private var reference = -18

        fun setCard(card: Boolean) {
            bg.color = if (card) Theme.PANEL else Theme.SCRIM
            invalidate()
        }

        fun setReference(db: Int) {
            if (reference != db) {
                reference = db
                shader = null   // the green/amber boundary moves with the reference (#63)
            }
            invalidate()
        }

        private var lastSetMs = 0L

        /** Levels in dBFS (-90 = silence). Timed on the uptime clock (1.1.6, #456: on the wall clock a
         *  clock set back froze the peak marker and one set forward dropped the needle at once). */
        fun set(leftDb: Float, rightDb: Float) {
            val now = android.os.SystemClock.uptimeMillis()
            val dt = if (lastSetMs == 0L) 30.0 else (now - lastSetMs).toDouble()
            lastSetMs = now
            var change = false
            for (i in 0..1) {
                val v = (if (i == 0) leftDb else rightDb).coerceIn(-90f, 0f)
                // fall back smoothly by time, rise instantly: the same however often it is called (#441)
                val nl = fall(level[i], v, dt)
                if (abs(nl - level[i]) > 0.2f) {
                    level[i] = nl
                    change = true
                }
                if (peakReleases(v, peak[i], peakAt[i], now)) {
                    peak[i] = v
                    peakAt[i] = now
                    change = true
                }
            }
            if (change)
                invalidate()
        }

        // -48..0 dB mapped linearly, anything quieter pinned left
        private fun x(db: Float, l: Float, w: Float) = l + w * maxOf(0f, (db + 48) / 48f)

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, Theme.dp(6f), Theme.dp(6f), bg)
            // turned with the phone (#418): standing bars when the box is tall
            GlyphTurn.withTurn(c, width.toFloat(), height.toFloat()) { bw, bh ->
                if (bw >= bh) drawAcross(c, bw, bh) else drawUp(c, bw, bh)
            }
        }

        /** The meter standing up (a tall box, the phone turned): bars rising from -48 to 0 dB. */
        private fun drawUp(c: Canvas, bw: Float, bh: Float) {
            val pad = Theme.dp(4f)
            val labelH = Theme.dp(12f)
            val scaleW = minOf(Theme.dp(18f), bw * 0.38f)
            val top = pad + Theme.dp(4f)
            val bottom = bh - pad - labelH
            val len = bottom - top
            val gap = Theme.dp(3f)
            val barW = (bw - pad * 2 - scaleW - gap) / 2f
            fun y(db: Float) = bottom - len * maxOf(0f, (db + 48) / 48f)
            txt.textSize = minOf(Theme.dp(9.5f), scaleW * 0.5f)
            for (db in SCALE) c.drawText(db.toString(), pad + scaleW / 2, y(db.toFloat()) + txt.textSize * 0.35f, txt)
            seg.shader = null
            for (i in 0..1) {
                val left = pad + scaleW + i * (barW + gap)
                c.drawRect(left, top, left + barW, bottom, dim)
                val ly = y(level[i])
                seg.color = when {
                    level[i] > -6f -> Theme.REC
                    level[i] > reference -> 0xFFE8C23A.toInt()
                    else -> 0xFF3FAE55.toInt()
                }
                c.drawRect(left, ly, left + barW, bottom, seg)
                val py = y(peak[i])
                c.drawRect(left, py - Theme.dp(1f), left + barW, py + Theme.dp(1f), peakP)
                c.drawText((i + 1).toString(), left + barW / 2, bh - pad - Theme.dp(1f), txt)
            }
            val ry = y(reference.toFloat())
            peakP.color = Theme.ACCENT
            c.drawRect(pad + scaleW - Theme.dp(3f), ry - Theme.dp(1f), pad + scaleW, ry + Theme.dp(1f), peakP)
            peakP.color = Theme.TEXT
            shader = null   // the across view makes its gradient again
            txt.textSize = Theme.dp(9.5f)
        }

        private fun drawAcross(c: Canvas, width: Float, height: Float) {
            // a short strip keeps its bars and leaves out what doesn't fit (1.4.5, #582: at 1200x540 the labels overlapped
            // and the scale touched the bars)
            val ma = app.reelmark.camera.ControlRules.meterAcross(height, Theme.dp(1f))
            val pad = ma[0]
            val labels = ma[2] > 0f
            val scale = ma[3] > 0f
            val l = pad + if (labels) Theme.dp(12f) else 0f
            val w = width - l - pad - Theme.dp(4f)
            val barH = ma[1]
            if (shader == null || shaderW != w) {
                shaderW = w
                val refX = (reference + 48) / 48f
                shader = LinearGradient(l, 0f, l + w, 0f,
                        intArrayOf(0xFF3FAE55.toInt(), 0xFF3FAE55.toInt(), 0xFFE8C23A.toInt(), 0xFFE8C23A.toInt(), Theme.REC),
                        floatArrayOf(0f, refX, refX + 0.01f, 0.86f, 0.9f), Shader.TileMode.CLAMP)
                seg.shader = shader
            }
            for (i in 0..1) {
                val top = pad + i * (barH + Theme.dp(3f))
                if (labels) {
                    num.textSize = minOf(Theme.dp(10f), barH + Theme.dp(3f))   // never taller than the bar and its gap (#588)
                    c.drawText((i + 1).toString(), pad + Theme.dp(5f), baseline(num, top + barH / 2), num)
                }
                c.drawRect(l, top, l + w, top + barH, dim)
                c.drawRect(l, top, x(level[i], l, w), top + barH, seg)
                val px = x(peak[i], l, w)
                c.drawRect(px - Theme.dp(1f), top, px + Theme.dp(1f), top + barH, peakP)
            }
            val sy = height - pad - Theme.dp(2f)
            txt.textSize = Theme.dp(9.5f)
            if (scale) for (db in SCALE)
                c.drawText(db.toString(), x(db.toFloat(), l, w), sy, txt)
            // reference level (-18 or -20 dBFS): a small amber mark under the bars
            val rx = x(reference.toFloat(), l, w)
            val top = pad + 2 * barH + Theme.dp(4f)
            peakP.color = Theme.ACCENT
            c.drawRect(rx - Theme.dp(1f), top, rx + Theme.dp(1f), top + Theme.dp(4f), peakP)
            peakP.color = Theme.TEXT
        }

        companion object {
            private val SCALE = intArrayOf(-48, -36, -24, -12, 0)

            /** The needle from [prev] towards a quieter [v] after [dtMs] (rising at once): a quarter of
             *  the way per 30 ms, as it fell per call at the idle meter's 33 calls a second (1.1.4,
             *  #441: the take meter calls less often, so its tails hung on). Pure; unit-tested. */
            /** The peak marker's hold (#456): a louder level takes it at once, else it lets go after
             *  1.5 s, or at once if the time read is before the peak's (a clock that went back
             *  never freezes it). Pure; unit-tested. */
            fun peakReleases(v: Float, peak: Float, peakAtMs: Long, nowMs: Long): Boolean =
                    v >= peak || nowMs - peakAtMs > PEAK_HOLD_MS || nowMs < peakAtMs

            const val PEAK_HOLD_MS = 1500L

            fun fall(prev: Float, v: Float, dtMs: Double): Float {
                if (v >= prev) return v
                val k = 1 - Math.pow(0.75, dtMs.coerceIn(0.0, 1000.0) / 30.0)
                return (prev - (prev - v) * k).toFloat()
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    /** Storage card: remaining record time, a fill bar, percent used and free space. */
    class Storage(c: Context) : View(c) {
        private val bg = Theme.fill(Theme.PANEL)
        private val big = Theme.text(17f, Theme.TEXT, Theme.BOLD)
        private val small = Theme.text(11.5f, Theme.TEXT_DIM, Theme.BOLD)
        private val track = Theme.fill(Theme.LINE)
        private val fillP = Theme.fill(Theme.ACCENT)
        private val icon = Theme.stroke(Theme.TEXT, 1.6f)
        private val r = RectF()
        private var remaining = "--:--"
        private var remainingShort = "--:--"
        private var narrow = false
        private var used = 0f
        private var free = ""
        private var rec = false

        fun setCard(card: Boolean) {
            bg.color = if (card) Theme.PANEL else Theme.SCRIM
            invalidate()
        }

        private var chip = false
        private val chipBg = Theme.fill(Theme.PANEL_HI)   // raised a little off the column's backing

        /** A narrow top bar (1.4.4, #568): the short time, and the icon only where it fits. */
        fun setNarrow(n: Boolean) {
            if (n != narrow) {
                narrow = n
                invalidate()
            }
        }

        /** A small one-line chip instead of the card (1.2.0, #479: sideways the card was one of three
         *  big boxes over the picture). */
        fun setChip(c: Boolean) {
            if (c != chip) {
                chip = c
                invalidate()
            }
        }

        fun set(remainingSec: Long, usedFrac: Float, freeBytes: Long, recording: Boolean) {
            val rem = if (remainingSec >= 3600)
                String.format(Locale.US, "%d:%02d:%02d", remainingSec / 3600, remainingSec / 60 % 60, remainingSec % 60)
            else
                String.format(Locale.US, "%02d:%02d", remainingSec / 60, remainingSec % 60)
            val fr = if (freeBytes >= 1_000_000_000L) "${freeBytes / 1_000_000_000L} GB free" else "${freeBytes / 1_000_000L} MB free"
            if (rem != remaining || abs(usedFrac - used) > 0.001f || fr != free || rec != recording) {
                remaining = rem
                remainingShort = app.reelmark.camera.ControlRules.shortRemaining(remainingSec)
                used = usedFrac
                free = fr
                rec = recording
                // TalkBack reads the card too (#250's round): the time left and the free space
                // (to the minute: a description that changed every second kept TalkBack and
                // uiautomator from ever seeing the screen settle)
                val spoken = "Recording time left " + (if (remainingSec >= 3600) "${remainingSec / 3600} h ${remainingSec / 60 % 60} min"
                else "${remainingSec / 60} min") + ", ${(usedFrac * 100).roundToInt()}% used, $fr"
                if (contentDescription != spoken) contentDescription = spoken
                invalidate()
            }
        }

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            val radius = if (chip) height / 2f else Theme.dp(8f)
            c.drawRoundRect(r, radius, radius, if (chip) chipBg else bg)
            // turned with the phone (#418): stacked when the box is tall
            GlyphTurn.withTurn(c, width.toFloat(), height.toFloat()) { bw, bh ->
                if (chip && bw >= bh) drawChip(c, bw, bh) else if (bw >= bh) drawAcross(c, bw, bh) else drawStacked(c, bw, bh)
            }
        }

        /** One line (#479): the card's icon, the time left, the free space at the right and the fill
         *  as a hairline along the bottom. */
        private fun drawChip(c: Canvas, w: Float, h: Float) {
            val pad = h * 0.42f
            val iconS = h * 0.6f
            big.textSize = h * 0.5f
            small.textSize = h * 0.4f
            // the icon only where the time fits beside it, the time smaller before it is cut (1.4.4, #568)
            val t = if (narrow) remainingShort else remaining
            val (withIcon, k) = app.reelmark.camera.ControlRules.chipFit(w, h, big.measureText(t))
            if (withIcon) Icons.draw(c, Icons.STORAGE, pad + iconS / 2, h / 2, iconS, icon, turn = false)
            val x = if (withIcon) pad + iconS + h * 0.3f else pad
            big.textSize *= k
            c.drawText(t, x, baseline(big, h / 2), big)
            val remaining = t
            val fw = small.measureText(free)
            if (x + big.measureText(remaining) + h * 0.4f + fw < w - pad) c.drawText(free, w - pad - fw, baseline(small, h / 2), small)
            val by = h - Theme.dp(3f)
            r.set(pad, by, w - pad, by + Theme.dp(1.5f))
            c.drawRect(r, track)
            fillP.color = if (rec) Theme.REC else Theme.ACCENT
            r.set(pad, by, pad + (w - 2 * pad) * maxOf(0.02f, used), by + Theme.dp(1.5f))
            c.drawRect(r, fillP)
            big.textSize = Theme.dp(17f)
            small.textSize = Theme.dp(11.5f)
        }

        /** The card stacked (a tall box, the phone turned): time left, the fill bar, used, free. */
        private fun drawStacked(c: Canvas, w: Float, h: Float) {
            val pad = Theme.dp(4f)
            val inner = w - pad * 2
            fun fit(p: Paint, s: String, size: Float) {
                p.textSize = size
                val tw = p.measureText(s)
                if (tw > inner) p.textSize = size * inner / tw
            }
            val iconS = minOf(inner * 0.7f, Theme.dp(24f))
            Icons.draw(c, Icons.STORAGE, w / 2, pad + iconS / 2, iconS, icon, turn = false)
            var y = pad + iconS + Theme.dp(10f)
            fit(big, remaining, Theme.dp(17f))
            big.textAlign = Paint.Align.CENTER
            c.drawText(remaining, w / 2, y + big.textSize * 0.8f, big)
            y += big.textSize + Theme.dp(8f)
            r.set(pad, y, w - pad, y + Theme.dp(4f))
            c.drawRoundRect(r, Theme.dp(2f), Theme.dp(2f), track)
            fillP.color = if (rec) Theme.REC else Theme.ACCENT
            r.set(pad, y, pad + inner * maxOf(0.02f, used), y + Theme.dp(4f))
            c.drawRoundRect(r, Theme.dp(2f), Theme.dp(2f), fillP)
            y += Theme.dp(18f)
            small.textAlign = Paint.Align.CENTER
            val u = "${(used * 100).roundToInt()}% used"
            fit(small, u, Theme.dp(11.5f))
            c.drawText(u, w / 2, y, small)
            y += small.textSize + Theme.dp(6f)
            fit(small, free, Theme.dp(11.5f))
            if (y < h - pad) c.drawText(free, w / 2, y, small)
            big.textAlign = Paint.Align.LEFT
            small.textAlign = Paint.Align.LEFT
            big.textSize = Theme.dp(17f)
            small.textSize = Theme.dp(11.5f)
        }

        private fun drawAcross(c: Canvas, w: Float, h: Float) {
            val iconW = h * 0.8f
            Icons.draw(c, Icons.STORAGE, Theme.dp(6f) + iconW / 2, h / 2, minOf(iconW, Theme.dp(30f)), icon, turn = false)
            val l = Theme.dp(10f) + iconW
            val rr = w - Theme.dp(10f)
            c.drawText(remaining, l, h * 0.40f, big)
            val by = h * 0.55f
            r.set(l, by, rr, by + Theme.dp(4f))
            c.drawRoundRect(r, Theme.dp(2f), Theme.dp(2f), track)
            fillP.color = if (rec) Theme.REC else Theme.ACCENT
            r.set(l, by, l + (rr - l) * maxOf(0.02f, used), by + Theme.dp(4f))
            c.drawRoundRect(r, Theme.dp(2f), Theme.dp(2f), fillP)
            val u = "${(used * 100).roundToInt()}% used"
            c.drawText(u, l, h * 0.86f, small)
            // the free space only where it doesn't run into the used share (1.4.5, with #583: '53 GB free' over '% used')
            if (l + small.measureText(u) + Theme.dp(6f) + small.measureText(free) <= rr) c.drawText(free, rr - small.measureText(free), h * 0.86f, small)
        }
    }

    // ------------------------------------------------------------------------------------------
    /** The big record button: amber ring with a red dot, a red rounded square while recording. */
    class RecordButton(c: Context) : View(c) {
        private var rec = false
        private var warn = false
        private val ring = Theme.stroke(Theme.TEXT, 3f)
        private val dot = Theme.fill(Theme.REC)
        private val bg = Theme.fill(0x66000000)
        private val warnP = Theme.text(26f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val r = RectF()

        init {
            contentDescription = "Record"
            isHapticFeedbackEnabled = true
        }

        fun set(recording: Boolean, warning: Boolean) {
            if (rec != recording || warn != warning) {
                rec = recording
                warn = warning
                if (!photo) contentDescription = if (recording) "Stop recording" else "Record"
                invalidate()
            }
        }

        // the Photo mode's shutter (#273): a white disc; while a timer, interval or long exposure
        // runs, an amber ring with its countdown or progress, or a stop square; while a still is
        // taken or saved, a ring that runs round the disc (1.4.0, #534: it showed the stop square)
        private var photo = false
        private var look = app.reelmark.camera.PhotoRules.ShutterLook.READY
        private val running get() = look != app.reelmark.camera.PhotoRules.ShutterLook.READY
        private var label: String? = null
        private val white = Theme.fill(Theme.TEXT)
        private val labelP = Theme.text(20f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val busyArc = Theme.stroke(Theme.ACCENT, 3.5f)
        private val busyDisc = Theme.fill((0x99 shl 24) or (Theme.TEXT and 0xFFFFFF))
        private val arcBox = RectF()

        fun setPhoto(isPhoto: Boolean, newLook: app.reelmark.camera.PhotoRules.ShutterLook, text: String?) {
            if (photo == isPhoto && look == newLook && label == text) return
            photo = isPhoto
            look = newLook
            label = text
            if (!isPhoto) contentDescription = if (rec) "Stop recording" else "Record"
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            val rad = s / 2f - Theme.dp(3f)
            c.drawCircle(cx, cy, rad, bg)
            if (photo) {
                ring.color = if (running) Theme.ACCENT else Theme.TEXT
                c.drawCircle(cx, cy, rad, ring)
                val t = label
                when {
                    look == app.reelmark.camera.PhotoRules.ShutterLook.BUSY -> {
                        // a still being taken: the disc dimmed and a quarter ring running round it
                        c.drawCircle(cx, cy, rad * 0.70f, busyDisc)
                        arcBox.set(cx - rad, cy - rad, cx + rad, cy + rad)
                        val a0 = (android.os.SystemClock.uptimeMillis() % 900L) * 360f / 900f
                        c.drawArc(arcBox, a0, 90f, false, busyArc)
                        postInvalidateOnAnimation()
                    }
                    running && t != null -> {
                        labelP.textSize = minOf(Theme.dp(20f), rad * 0.62f)
                        labelP.color = Theme.ACCENT
                        c.drawText(t, cx, baseline(labelP, cy), labelP)
                    }
                    running -> {
                        val q = rad * 0.38f
                        r.set(cx - q, cy - q, cx + q, cy + q)
                        c.drawRoundRect(r, Theme.dp(4f), Theme.dp(4f), white)
                    }
                    else -> c.drawCircle(cx, cy, rad * 0.78f, white)
                }
                return
            }
            ring.color = if (rec) Theme.REC else Theme.TEXT
            c.drawCircle(cx, cy, rad, ring)
            if (rec) {
                val q = rad * 0.46f
                r.set(cx - q, cy - q, cx + q, cy + q)
                c.drawRoundRect(r, Theme.dp(5f), Theme.dp(5f), dot)
            } else {
                c.drawCircle(cx, cy, rad * 0.62f, dot)
            }
            if (warn)
                c.drawText("!", cx, baseline(warnP, cy), warnP)
        }

        /** Held (true, after [holdAfterMs] with the finger still down) and released (false) (1.3.1, #496). */
        var onHold: ((Boolean) -> Unit)? = null
        var holdAfterMs = 350L
        private var holding = false
        private val holdStart = Runnable {
            holding = true
            onHold?.invoke(true)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            // react on finger down: recording starts with no tap-up delay
            if (e.actionMasked == MotionEvent.ACTION_DOWN && isEnabled) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                performClick()
                holding = false
                if (onHold != null) postDelayed(holdStart, holdAfterMs)
                return true
            }
            if (e.actionMasked == MotionEvent.ACTION_UP || e.actionMasked == MotionEvent.ACTION_CANCEL) {
                removeCallbacks(holdStart)
                if (holding) {
                    holding = false
                    onHold?.invoke(false)
                }
                return true
            }
            return e.actionMasked != MotionEvent.ACTION_DOWN || super.onTouchEvent(e)
        }

        override fun performClick() = super.performClick()
    }

    // ------------------------------------------------------------------------------------------
    /** A small round button over the picture (0.5.1: rotate, hide or show the controls, pause):
     *  an icon on a dark disc, an optional short badge (the rotate button's choice), lit when on. */
    class RoundButton(c: Context, private var icon: Int, name: String) : View(c) {
        private val bg = Theme.fill(0x99000000.toInt())
        private val litBg = Theme.fill(Theme.ACCENT)
        private val stroke = Theme.stroke(Theme.TEXT, 1.8f)
        private val badgeP = Theme.text(9.5f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private var on = false
        private var badge: String? = null

        init {
            contentDescription = name
            isClickable = true
            isHapticFeedbackEnabled = true
        }

        fun set(iconId: Int, lit: Boolean, badgeText: String?, name: String) {
            if (icon == iconId && on == lit && badge == badgeText && contentDescription == name) return
            icon = iconId
            on = lit
            badge = badgeText
            contentDescription = name
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            c.drawCircle(cx, cy, s / 2f - Theme.dp(1f), if (on) litBg else bg)
            stroke.color = if (on) Theme.ACCENT_INK else Theme.TEXT
            val b = badge
            // the icon and its caption (UP, AUTO) turn together with the phone (#418)
            c.save()
            if (GlyphTurn.deg != 0f) c.rotate(GlyphTurn.deg, cx, cy)
            Icons.draw(c, icon, cx, if (b != null) cy - s * 0.08f else cy, s * 0.56f, stroke, turn = false)
            if (b != null) {
                badgeP.color = if (on) Theme.ACCENT_INK else Theme.TEXT
                badgeP.textSize = s * 0.22f
                c.drawText(b, cx, cy + s * 0.38f, badgeP)
            }
            c.restore()
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP && e.x in 0f..width.toFloat() && e.y in 0f..height.toFloat()) {
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                performClick()
            }
            return true
        }

        override fun performClick() = super.performClick()
    }

    // ------------------------------------------------------------------------------------------
    /** A row of parameter readouts: small label (+ auto badge or lock) above a large value. */
    class ReadoutStrip(c: Context) : View(c) {
        class Cell(var label: String) {
            var value = ""
            var auto = false
            var locked = false
            var enabled = true
            var selected = false
            var warn = false
        }

        companion object {
            /** What TalkBack says for a readout's caption (#255): the same names as the rulers
             *  ("Frame rate", "ISO", "White balance"), not the caption spelled as a word. Pure. */
            fun spokenName(caption: String): String = when (caption.uppercase(Locale.US)) {
                "LENS" -> "Lens"
                "FPS" -> "Frame rate"
                "SHUTTER" -> "Shutter"
                "IRIS" -> "Iris"
                "ISO" -> "ISO"
                "WB" -> "White balance"
                "TINT" -> "Tint"
                "EV" -> "Exposure compensation"
                else -> caption
            }
        }

        private var cells = emptyArray<Cell>()
        private var weights: FloatArray? = null
        /** 0: one row; else a grid of that many columns (1.2.0, #479: sideways the readouts are a
         *  grid in the left column, not a row over the picture). */
        private var columns = 0
        private val box = RectF()

        fun setColumns(c: Int) {
            if (c != columns) {
                columns = c
                invalidate()
                nodes.changed()
            }
        }

        /** Cell [i]'s box in a strip [w] x [h] laid out as now (1.4.0, #535: where a popover it opens is anchored); null
         *  when it is hidden. */
        fun cellRectIn(i: Int, w: Float, h: Float): FloatArray? {
            if (columns <= 0) {
                var total = 0f
                var before = 0f
                for (k in cells.indices) {
                    val wk = weights?.getOrNull(k) ?: 1f
                    if (k < i) before += wk
                    total += wk
                }
                val wi = weights?.getOrNull(i) ?: 1f
                if (total <= 0f || wi <= 0f) return null
                return floatArrayOf(w * before / total, 0f, w * (before + wi) / total, h)
            }
            val shown = cells.indices.filter { (weights?.getOrNull(it) ?: 1f) > 0f }
            val k = shown.indexOf(i)
            if (k < 0) return null
            return app.reelmark.camera.ControlRules.gridCell(k, shown.size, columns, w, h)
        }

        /** Cell [i]'s box; false when it is hidden (Settings > Readouts shown). */
        private fun cellBox(i: Int, out: RectF): Boolean {
            if (columns <= 0) {
                out.set(cellX(i), 0f, cellX(i + 1), height.toFloat())
                return out.width() >= 1f
            }
            val shown = cells.indices.filter { (weights?.getOrNull(it) ?: 1f) > 0f }
            val k = shown.indexOf(i)
            if (k < 0) {
                out.setEmpty()
                return false
            }
            val g = app.reelmark.camera.ControlRules.gridCell(k, shown.size, columns, width.toFloat(), height.toFloat())
            out.set(g[0], g[1], g[2], g[3])
            return true
        }

        private val nodeBox = RectF()
        private var onItem: OnItem? = null
        private val lab = Theme.text(12f, Theme.TEXT, Theme.BOLD)
        private val v = Theme.text(22f, Theme.TEXT, Theme.BOLD)
        private val badge = Theme.fill(Theme.ACCENT)
        private val badgeTxt = Theme.text(9.5f, Theme.ACCENT_INK, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val sel = Theme.fill(Theme.ACCENT)
        private val lockP = Theme.stroke(Theme.TEXT, 1.4f)
        private val r = RectF()

        fun setCells(cells: Array<Cell>, weights: FloatArray?) {
            this.cells = cells
            this.weights = weights
            invalidate()
            nodes.changed()
        }

        /** The cells' values or states changed (they are changed in place): TalkBack reads them afresh. */
        fun cellsChanged() = nodes.changed()

        // TalkBack: one node per readout, "Shutter 1/100, auto"; a click opens it as a tap does (#242)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = cells.size
            override fun bounds(i: Int, out: Rect) {
                cellBox(i, nodeBox)
                out.set(nodeBox.left.toInt(), nodeBox.top.toInt(), nodeBox.right.toInt(), nodeBox.bottom.toInt())
            }
            override fun label(i: Int) = cells[i].let { c ->
                spokenName(c.label) + " " + c.value + (if (c.locked) ", locked" else if (c.auto) ", auto" else "")
            }
            override fun enabled(i: Int) = cells[i].enabled
            override fun selected(i: Int) = cells[i].selected
            override fun present(i: Int) = cellBox(i, nodeBox) || width == 0
            override fun click(i: Int) {
                onItem?.onItem(this@ReadoutStrip, i)
            }
        })

        override fun getAccessibilityNodeProvider() = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        private var downItem = BarTouch.NONE

        private val hitBox = RectF()

        private fun hitCell(x: Float, y: Float) = cells.indices.firstOrNull { cellBox(it, hitBox) && hitBox.contains(x, y) } ?: BarTouch.NONE

        /** Drawn over the preview: a soft shadow under the text. */
        fun setOverlay(o: Boolean) {
            if (o) {
                lab.setShadowLayer(Theme.dp(3f), 0f, 0f, 0xCC000000.toInt())
                v.setShadowLayer(Theme.dp(4f), 0f, 0f, 0xCC000000.toInt())
            } else {
                lab.clearShadowLayer()
                v.clearShadowLayer()
            }
            invalidate()
        }

        fun setOnItem(l: OnItem?) {
            onItem = l
        }

        private fun cellX(i: Int): Float {
            var total = 0f
            var before = 0f
            for (k in cells.indices) {
                val wk = weights?.get(k) ?: 1f
                if (k < i) before += wk
                total += wk
            }
            return width * before / total
        }

        /** Whether the cell [i] (its box in [box]) would need its caption below [ControlRules.BOX_BADGE_MIN] beside a boxed A. */
        private fun needsDot(i: Int, cell: Cell): Boolean {
            if (!cell.auto || cell.locked) return false
            val h = box.height()
            lab.textSize = if (columns > 0) minOf(Theme.dp(12f), h * 0.28f) else minOf(Theme.dp(12f), h * 0.22f)
            val pad = (box.width() * 0.08f).coerceIn(Theme.dp(3f), Theme.dp(6f))
            return app.reelmark.camera.ControlRules.labelScale(lab.measureText(cell.label), Theme.dp(4f) + lab.textSize * 1.05f,
                    box.width() - pad * 1.5f) < app.reelmark.camera.ControlRules.BOX_BADGE_MIN
        }

        /** How a cell's caption fits (#560, #570): the caption (or its short form), the room the lock or dot keeps, the
         *  boxed A's width, the room for the words and the scale this cell alone would need. */
        private class CaptionFit(val label: String, val fixedW: Float, val boxW: Float, val wordsRoom: Float, val scale: Float, val dot: Boolean)

        /** [cell]'s caption fit in a box [x0]..[x1] wide and [h] tall, with [dots] for the auto mark; [lab] at its full size. */
        private fun captionFit(cell: Cell, x0: Float, x1: Float, h: Float, dots: Boolean): CaptionFit {
            lab.textSize = if (columns > 0) minOf(Theme.dp(12f), h * 0.28f) else minOf(Theme.dp(12f), h * 0.22f)
            val pad = ((x1 - x0) * 0.08f).coerceIn(Theme.dp(3f), Theme.dp(6f))
            val room = x1 - x0 - pad * 1.5f
            val gap = Theme.dp(4f)
            val dot = cell.auto && !cell.locked && dots
            // the lock and the dot keep their size and take their room first; the boxed A shrinks with the words
            val fixedW = when {
                cell.locked -> gap + Theme.dp(12f)
                dot -> Theme.dp(2f) + Theme.dp(4.5f)
                else -> 0f
            }
            val boxW = if (cell.auto && !cell.locked && !dot) gap + lab.textSize * 1.05f else 0f
            val wordsRoom = room - fixedW
            // the short form where the whole caption won't fit even at the smallest size (SHUTTER: SHTR)
            val label = if ((lab.measureText(cell.label) + boxW) * app.reelmark.camera.ControlRules.LABEL_MIN > wordsRoom)
                app.reelmark.camera.ControlRules.shortLabel(cell.label) else cell.label
            return CaptionFit(label, fixedW, boxW, wordsRoom, app.reelmark.camera.ControlRules.labelScale(lab.measureText(label), boxW, wordsRoom), dot)
        }

        override fun onDraw(c: Canvas) {
            // the auto badge the same in every cell: dots for all where one cell has no room for the boxed A (#560)
            val dots = cells.withIndex().any { (i, cell) -> cellBox(i, box) && needsDot(i, cell) }
            // one caption size for the whole row: the smallest any cell needs (1.4.4, #570: each cell scaled on its own,
            // so IRIS and WB came out larger than LENS and ISO beside them)
            val rowScale = app.reelmark.camera.ControlRules.rowLabelScale(cells.withIndex().mapNotNull { (i, cell) ->
                if (cellBox(i, box)) captionFit(cell, box.left, box.right, box.height(), dots).scale else null
            })
            for ((i, cell) in cells.withIndex()) {
                if (!cellBox(i, box)) continue   // hidden (Settings > Readouts shown)
                val x0 = box.left
                val x1 = box.right
                val h = box.height()
                // a grid's cells are shorter: the caption a little larger for its height (#479)
                val valSize = if (columns > 0) minOf(Theme.dp(20f), h * 0.46f) else minOf(Theme.dp(22f), h * 0.42f)
                v.textSize = valSize
                lab.textSize = if (columns > 0) minOf(Theme.dp(12f), h * 0.28f) else minOf(Theme.dp(12f), h * 0.22f)
                c.save()
                c.translate(0f, box.top)
                // a narrow cell's padding smaller too (1.4.3, #560: at 540 px wide 6 dp took half a cell)
                val pad = ((x1 - x0) * 0.08f).coerceIn(Theme.dp(3f), Theme.dp(6f))
                if (cell.selected) {
                    r.set(x0 + Theme.dp(2f), Theme.dp(2f), x1 - Theme.dp(2f), h - Theme.dp(2f))
                    c.drawRoundRect(r, Theme.dp(6f), Theme.dp(6f), sel)
                }
                v.color = when {
                    cell.selected -> Theme.ACCENT_INK
                    !cell.enabled -> Theme.TEXT_OFF
                    cell.warn -> Theme.WARN
                    else -> Theme.TEXT
                }
                lab.color = if (cell.selected) Theme.ACCENT_INK else if (cell.enabled) Theme.TEXT_DIM else Theme.TEXT_OFF
                // the cell's words turn in place with the phone (#413), made small enough to fit
                val g = GlyphTurn.deg
                c.save()
                if (g != 0f) {
                    val k = GlyphTurn.fitScale(x1 - x0, h, g)
                    c.rotate(g, (x0 + x1) / 2, h / 2)
                    c.scale(k, k, (x0 + x1) / 2, h / 2)
                }
                val lx = x0 + pad
                val ly = h * 0.36f
                // the caption and its badge made smaller to fit the cell, and shortened below the smallest size (1.4.3,
                // #560: at 540 px wide with large text the captions ran into each other and TINT was cut)
                val gap = Theme.dp(4f)
                val fit = captionFit(cell, x0, x1, h, dots)   // sets lab to the caption's full size
                val dot = fit.dot
                val fixedW = fit.fixedW
                val boxW = fit.boxW
                val wordsRoom = fit.wordsRoom
                val label = fit.label
                val ls = rowScale   // the row's one scale (#570)
                if (ls < 1f) lab.textSize *= ls
                // (a pixel to spare: the scaled words measure a fraction wider than the scale says)
                val keep = app.reelmark.camera.ControlRules.labelKeep(label.length, wordsRoom - boxW * ls + 1f, lab.measureText(label)) {
                    lab.measureText(label, 0, it) + lab.measureText("\u2026")
                }
                val shown = if (keep >= label.length) label else label.substring(0, keep) + "\u2026"
                c.drawText(shown, lx, ly, lab)
                val bx = lx + lab.measureText(shown) + if (dot) Theme.dp(2f) else if (fixedW > 0f) gap else gap * ls
                val bRoom = x1 - pad * 0.5f - bx   // the badge never past the cell's edge
                if (cell.locked) {
                    lockP.color = if (cell.selected) Theme.ACCENT_INK else Theme.TEXT
                    val ks = minOf(Theme.dp(12f), bRoom)
                    if (ks >= Theme.dp(6f)) Icons.draw(c, Icons.LOCK, bx + ks / 2, ly - lab.textSize * 0.35f, ks, lockP, turn = false)
                } else if (cell.auto) {
                    val bs = lab.textSize * 1.05f
                    badge.color = if (cell.selected) Theme.ACCENT_INK else Theme.ACCENT
                    if (!dot && bs <= bRoom) {
                        r.set(bx, ly - bs * 0.92f, bx + bs, ly + bs * 0.08f)
                        badgeTxt.color = if (cell.selected) Theme.ACCENT else Theme.ACCENT_INK
                        badgeTxt.textSize = bs * 0.8f
                        c.drawRoundRect(r, Theme.dp(2f), Theme.dp(2f), badge)
                        c.drawText("A", r.centerX(), baseline(badgeTxt, r.centerY()), badgeTxt)
                    } else if (bRoom >= Theme.dp(3f)) {
                        // no room for the A: a dot in the accent says auto
                        val rad = minOf(Theme.dp(2.25f), bRoom / 2)
                        c.drawCircle(bx + rad, ly - lab.textSize * 0.35f, rad, badge)
                    }
                }
                val maxW = x1 - x0 - pad * 1.5f
                val vw = v.measureText(cell.value)
                if (vw > maxW)
                    v.textSize = valSize * maxW / vw
                c.drawText(cell.value, lx, h * 0.80f, v)
                v.textSize = valSize
                c.restore()
                c.restore()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val l = onItem
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downItem = hitCell(e.x, e.y)
                MotionEvent.ACTION_CANCEL -> downItem = BarTouch.NONE
                MotionEvent.ACTION_UP -> {
                    // only on the cell the finger went down on, lifted inside the strip (#245)
                    val i = BarTouch.itemOnLift(downItem, hitCell(e.x, e.y), inside(e))
                    downItem = BarTouch.NONE
                    if (l != null && i != BarTouch.NONE && cells[i].enabled) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        l.onItem(this, i)
                    }
                }
            }
            return true
        }
    }

    // ------------------------------------------------------------------------------------------
    /** A row (or column) of icon buttons; each may show as selected and carry an "A" badge. */
    class IconBar(c: Context) : View(c) {
        private var icons = IntArray(0)
        private var selected = BooleanArray(0)
        private var auto = BooleanArray(0)
        /** A word shown on an icon instead of the auto badge's A (1.4.3, #556: AF / MF on the focus tool). */
        private var badges = arrayOfNulls<String>(0)

        fun setBadge(i: Int, text: String?) {
            if (badges.size != icons.size) badges = arrayOfNulls(icons.size)
            if (i in badges.indices && badges[i] != text) {
                badges[i] = text
                invalidate()
            }
        }
        private var enabled = BooleanArray(0)
        private var descriptions = emptyArray<String>()
        private var vertical = false

        /** Icon [i]'s slot (left, top, right, bottom) in a bar [w] x [h]: where a popover it opens is anchored (1.4.0, #535). */
        fun slotRect(i: Int, w: Float, h: Float): FloatArray {
            val s = (if (vertical) h else w) / maxOf(1, icons.size)
            return if (vertical) floatArrayOf(0f, s * i, w, s * (i + 1)) else floatArrayOf(s * i, 0f, s * (i + 1), h)
        }

        private var onItem: OnItem? = null
        private val icon = Theme.stroke(Theme.TEXT, 1.6f)
        private val sel = Theme.fill(Theme.ACCENT)
        private val a = Theme.text(11f, Theme.TEXT, Theme.BOLD)
        private val r = RectF()
        private var iconDp = 26f
        private var overlay = false

        fun setIcons(icons: IntArray, descriptions: Array<String>) {
            this.icons = icons
            this.descriptions = descriptions
            selected = BooleanArray(icons.size)
            auto = BooleanArray(icons.size)
            enabled = BooleanArray(icons.size) { true }
            invalidate()
            nodes.changed()
        }

        // TalkBack: one node per tool, named by its description (#242)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = icons.size
            override fun bounds(i: Int, out: Rect) {
                val s = slot()
                if (vertical) out.set(0, (s * i).toInt(), width, (s * (i + 1)).toInt())
                else out.set((s * i).toInt(), 0, (s * (i + 1)).toInt(), height)
            }
            override fun label(i: Int) = (descriptions.getOrNull(i) ?: "Tool ${i + 1}") + if (auto[i]) ", auto" else ""
            // the record button's gap in the landscape rail: no icon, no name, no node (#257)
            override fun present(i: Int) = IconBar.isItem(icons.getOrElse(i) { 0 }, descriptions.getOrNull(i))
            override fun enabled(i: Int) = enabled[i]
            override fun selected(i: Int) = selected[i]
            override fun click(i: Int) {
                onItem?.onItem(this@IconBar, i)
            }
        })

        override fun getAccessibilityNodeProvider() = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        private var downItem = BarTouch.NONE

        private fun hitIcon(e: MotionEvent) =
                if (icons.isEmpty()) BarTouch.NONE else ((if (vertical) e.y else e.x) / slot()).toInt().coerceIn(0, icons.size - 1)

        fun setVertical(v: Boolean) {
            vertical = v
            invalidate()
        }

        fun setIconSize(dp: Float) {
            iconDp = dp
            invalidate()
        }

        fun setOverlay(o: Boolean) {
            overlay = o
            invalidate()
        }

        fun setState(i: Int, isSelected: Boolean, isAuto: Boolean) {
            if (selected[i] != isSelected || auto[i] != isAuto) {
                selected[i] = isSelected
                auto[i] = isAuto
                invalidate()
                nodes.changed()
            }
        }

        fun setItemEnabled(i: Int, e: Boolean) {
            if (enabled[i] != e) {
                enabled[i] = e
                invalidate()
            }
        }

        fun setOnItem(l: OnItem?) {
            onItem = l
        }

        private fun slot() = (if (vertical) height else width) / maxOf(1, icons.size).toFloat()

        override fun onDraw(c: Canvas) {
            val s = slot()
            val size = minOf(Theme.dp(iconDp), minOf(s, (if (vertical) width else height).toFloat()) * 0.62f)
            for (i in icons.indices) {
                val cx = if (vertical) width / 2f else s * (i + 0.5f)
                val cy = if (vertical) s * (i + 0.5f) else height / 2f
                if (selected[i]) {
                    val half = size * 0.8f
                    r.set(cx - half, cy - half, cx + half, cy + half)
                    c.drawRoundRect(r, Theme.dp(8f), Theme.dp(8f), sel)
                }
                val col = if (selected[i]) Theme.ACCENT_INK else if (enabled[i]) Theme.TEXT else Theme.TEXT_OFF
                icon.color = col
                if (overlay && !selected[i]) icon.setShadowLayer(Theme.dp(3f), 0f, 0f, 0xCC000000.toInt()) else icon.clearShadowLayer()
                // the icon and its A badge turn together with the phone (#429)
                c.save()
                if (GlyphTurn.deg != 0f) c.rotate(GlyphTurn.deg, cx, cy)
                val word = badges.getOrNull(i)
                Icons.draw(c, icons[i], cx - if (auto[i] || word != null) size * 0.22f else 0f, cy, size, icon, turn = false)
                if (word != null) {
                    a.color = col
                    a.textSize = size * 0.34f
                    c.drawText(word, cx + size * 0.34f, cy + size * 0.13f, a)
                } else if (auto[i]) {
                    a.color = col
                    a.textSize = size * 0.42f
                    c.drawText("A", cx + size * 0.38f, cy + size * 0.16f, a)
                }
                c.restore()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val l = onItem
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downItem = hitIcon(e)
                MotionEvent.ACTION_CANCEL -> downItem = BarTouch.NONE
                MotionEvent.ACTION_UP -> {
                    // only on the icon the finger went down on, lifted inside the bar (#245)
                    val i = BarTouch.itemOnLift(downItem, hitIcon(e), inside(e))
                    downItem = BarTouch.NONE
                    if (l != null && i != BarTouch.NONE && enabled[i]) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        l.onItem(this, i)
                    }
                }
            }
            return true
        }

        fun description(i: Int) = descriptions[i]

        companion object {
            /** Whether an icon slot is a real item (#257): it has an icon or a name. Pure. */
            fun isItem(icon: Int, description: String?) = icon != 0 || !description.isNullOrEmpty()
        }
    }

    // ------------------------------------------------------------------------------------------
    /** Option chips: text (optionally with an icon above), one or several highlighted. */
    class ChipRow(c: Context) : View(c) {
        private var labels = emptyArray<String>()
        private var icons: IntArray? = null
        private var on = BooleanArray(0)
        private var enabled = BooleanArray(0)
        private var onItem: OnItem? = null
        private var vertical = false
        private val txt = Theme.text(13f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val sel = Theme.fill(Theme.ACCENT)
        private val icon = Theme.stroke(Theme.TEXT, 1.5f)
        private val r = RectF()

        /** How many chips it holds (1.4.0, #535: a popover is sized to them). */
        val count: Int get() = labels.size

        fun setChips(labels: Array<String>, icons: IntArray?) {
            this.labels = labels
            this.icons = icons
            descriptions = null
            on = BooleanArray(labels.size)
            enabled = BooleanArray(labels.size) { true }
            invalidate()
            nodes.changed()
        }

        /** Names for TalkBack where a chip shows only an icon (#242). */
        fun setDescriptions(d: Array<String>) {
            descriptions = d
            nodes.changed()
        }

        private var descriptions: Array<String>? = null

        fun setOn(i: Int, v: Boolean) {
            if (i in on.indices && on[i] != v) {
                on[i] = v
                invalidate()
                nodes.changed()
            }
        }

        fun setOnlyOn(index: Int) {
            for (i in on.indices)
                on[i] = i == index
            invalidate()
            nodes.changed()
        }

        fun setChipEnabled(i: Int, v: Boolean) {
            if (i in enabled.indices) {
                enabled[i] = v
                invalidate()
                nodes.changed()
            }
        }

        // TalkBack: one node per chip (lens, mode, option), selected when on (#242)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = labels.size
            override fun bounds(i: Int, out: Rect) {
                val n = labels.size
                if (!vertical) {
                    val slot = width / n.toFloat()
                    out.set((slot * i).toInt(), 0, (slot * (i + 1)).toInt(), height)
                } else {
                    val slot = minOf(height / n.toFloat(), Theme.dp(64f))
                    val top = (height - slot * n) / 2
                    val y0 = top + slot * (n - 1 - i)
                    out.set(0, y0.toInt(), width, (y0 + slot).toInt())
                }
            }
            override fun label(i: Int) = descriptions?.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: labels[i].ifEmpty { "Option ${i + 1}" }
            override fun enabled(i: Int) = enabled[i]
            override fun selected(i: Int) = on[i]
            override fun click(i: Int) {
                onItem?.onItem(this@ChipRow, i)
            }
        })

        override fun getAccessibilityNodeProvider() = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        private var downItem = BarTouch.NONE

        fun count() = labels.size

        /** Stack the chips top to bottom, first chip at the bottom (as the vertical ruler). */
        fun setVertical(v: Boolean) {
            vertical = v
            invalidate()
        }

        fun setOnItem(l: OnItem?) {
            onItem = l
        }

        private fun iconAt(i: Int) = icons?.getOrNull(i) ?: 0

        private fun colour(i: Int) = if (on[i]) Theme.ACCENT_INK else if (enabled[i]) Theme.TEXT else Theme.TEXT_OFF

        override fun onDraw(c: Canvas) {
            val n = labels.size
            if (n == 0)
                return
            if (vertical) {
                drawVertical(c, n)
                return
            }
            val slot = width / n.toFloat()
            val h = height.toFloat()
            for (i in 0 until n) {
                val cx = slot * (i + 0.5f)
                val hasIcon = iconAt(i) != 0
                val chipW = minOf(slot - Theme.dp(6f), maxOf(txt.measureText(labels[i]) + Theme.dp(20f), Theme.dp(if (hasIcon) 52f else 44f)))
                if (on[i]) {
                    r.set(cx - chipW / 2, h * 0.12f, cx + chipW / 2, h * 0.88f)
                    c.drawRoundRect(r, Theme.dp(8f), Theme.dp(8f), sel)
                }
                txt.color = colour(i)
                icon.color = colour(i)
                // words alone may take more of a low row (1.2.1: the frame-rate panel in a tablet's strip)
                txt.textSize = minOf(Theme.dp(13f), h * (if (hasIcon) 0.26f else 0.34f))
                // a long label (a look's name) is made smaller to fit its slot, never run into the next
                val room = slot - Theme.dp(8f)
                val tw = txt.measureText(labels[i])
                if (tw > room && tw > 0) txt.textSize *= room / tw
                if (hasIcon) {
                    Icons.draw(c, iconAt(i), cx, h * 0.38f, minOf(h * 0.38f, Theme.dp(24f)), icon)
                    if (labels[i].isNotEmpty())
                        c.drawText(labels[i], cx, h * 0.80f, txt)
                } else {
                    c.drawText(labels[i], cx, baseline(txt, h / 2), txt)
                }
            }
        }

        private fun drawVertical(c: Canvas, n: Int) {
            val w = width.toFloat()
            val slot = minOf(height / n.toFloat(), Theme.dp(64f))
            val top = (height - slot * n) / 2
            for (i in 0 until n) {
                val cy = top + slot * (n - 1 - i + 0.5f)
                val hasIcon = iconAt(i) != 0
                if (on[i]) {
                    r.set(Theme.dp(3f), cy - slot * 0.42f, w - Theme.dp(3f), cy + slot * 0.42f)
                    c.drawRoundRect(r, Theme.dp(8f), Theme.dp(8f), sel)
                }
                txt.color = colour(i)
                icon.color = colour(i)
                txt.textSize = minOf(Theme.dp(12.5f), slot * 0.3f)
                when {
                    hasIcon && labels[i].isEmpty() -> Icons.draw(c, iconAt(i), w / 2, cy, minOf(slot * 0.6f, Theme.dp(24f)), icon)
                    hasIcon -> {
                        Icons.draw(c, iconAt(i), w / 2, cy - slot * 0.14f, minOf(slot * 0.42f, Theme.dp(20f)), icon)
                        drawFitting(c, labels[i], w / 2, cy + slot * 0.32f, w - Theme.dp(6f))
                    }
                    else -> drawFitting(c, labels[i], w / 2, baseline(txt, cy), w - Theme.dp(6f))
                }
            }
        }

        /** A chip's words whole, made smaller to fit a narrow column (1.2.1, #485: "16 MB/min" and
         *  "Lapse off" were cut off on a phone), never below 8.5 dp. */
        private fun drawFitting(c: Canvas, s: String, x: Float, y: Float, max: Float) {
            val base = txt.textSize
            txt.textSize = app.reelmark.camera.ControlRules.fittingTextSize(base, txt.measureText(s), max, Theme.dp(8.5f))
            // cut only when still too wide at the smallest size, not for a fraction of a pixel
            c.drawText(if (txt.measureText(s) > max + 1f) fit(s, max) else s, x, y, txt)
            txt.textSize = base
        }

        private fun fit(s: String, max: Float): String {
            var t = s
            while (txt.measureText(t) > max && t.length > 3) t = t.dropLast(1)
            return t
        }

        private fun hit(e: MotionEvent): Int {
            val n = labels.size
            if (!vertical)
                return (e.x / (width / n.toFloat())).toInt().coerceIn(0, n - 1)
            val slot = minOf(height / n.toFloat(), Theme.dp(64f))
            val top = (height - slot * n) / 2
            val k = floor((e.y - top) / slot).toInt()
            return if (k < 0 || k >= n) -1 else n - 1 - k
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val l = onItem
            if (labels.isEmpty()) return true
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downItem = hit(e)
                MotionEvent.ACTION_CANCEL -> downItem = BarTouch.NONE
                MotionEvent.ACTION_UP -> {
                    // only on the chip the finger went down on, lifted inside the row (#245)
                    val i = BarTouch.itemOnLift(downItem, hit(e), inside(e))
                    downItem = BarTouch.NONE
                    if (l != null && i != BarTouch.NONE && enabled[i]) {
                        performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                        l.onItem(this, i)
                    }
                }
            }
            return true
        }
    }

    // ------------------------------------------------------------------------------------------
    /** Bottom tab bar in portrait, a side rail in landscape. */
    class TabBar(c: Context) : View(c) {
        // Photo and Video are the camera in each mode (#273)
        private val labels = arrayOf("Photo", "Video", "Media", "Settings")
        private val icons = intArrayOf(Icons.STILL, Icons.CAMERA, Icons.MEDIA, Icons.SETTINGS)
        private var current = 0
        private var vertical = false
        private var onItem: OnItem? = null
        private val bg = Theme.fill(Theme.DEEP)
        private val icon = Theme.stroke(Theme.TEXT_DIM, 1.6f)
        private val txt = Theme.text(11.5f, Theme.TEXT_DIM, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
        private val sel = Theme.fill((0x33 shl 24) or (Theme.ACCENT and 0xFFFFFF))   // the accent, faint (B13)
        private val r = RectF()

        fun setVertical(v: Boolean) {
            vertical = v
            invalidate()
        }

        private var compact = false

        /** Icons only (1.2.0, #479: sideways the tabs are a slim strip at the far edge; TalkBack still
         *  reads each tab's name). */
        fun setCompact(c: Boolean) {
            if (c != compact) {
                compact = c
                invalidate()
            }
        }

        fun setCurrent(i: Int) {
            current = i
            invalidate()
            nodes.changed()
        }

        private fun slot() = (if (vertical) height else width) / labels.size.toFloat()

        // TalkBack: the tabs Camera, Media, Settings, the current one selected (#242)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = labels.size
            override fun bounds(i: Int, out: Rect) {
                val s = slot()
                if (vertical) out.set(0, (s * i).toInt(), width, (s * (i + 1)).toInt())
                else out.set((s * i).toInt(), 0, (s * (i + 1)).toInt(), height)
            }
            override fun label(i: Int) = labels[i]
            override fun selected(i: Int) = i == current
            override fun click(i: Int) {
                onItem?.onItem(this@TabBar, i)
            }
        })

        override fun getAccessibilityNodeProvider() = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        /** Test hook (#242): the click TalkBack would make on tab [i]'s node. */
        fun clickNodeForTest(i: Int) = nodes.performAction(i, android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null)

        private var downItem = BarTouch.NONE

        private fun hitTab(e: MotionEvent) = ((if (vertical) e.y else e.x) / slot()).toInt().coerceIn(0, labels.size - 1)

        fun setOnItem(l: OnItem?) {
            onItem = l
        }

        override fun onDraw(c: Canvas) {
            c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bg)
            val n = labels.size
            val slot = (if (vertical) height else width) / n.toFloat()
            val cell = (if (vertical) width else height).toFloat()
            for (i in 0 until n) {
                val cx = if (vertical) width / 2f else slot * (i + 0.5f)
                val cy = if (vertical) slot * (i + 0.5f) else height / 2f
                if (i == current) {
                    val hw = minOf(slot, cell) * (if (compact) 0.36f else 0.42f)
                    val hh = if (compact) hw else cell * 0.42f
                    r.set(cx - hw, cy - hh, cx + hw, cy + hh)
                    c.drawRoundRect(r, Theme.dp(10f), Theme.dp(10f), sel)
                }
                val col = if (i == current) Theme.ACCENT else Theme.TEXT_DIM
                icon.color = col
                txt.color = col
                // the tab's icon and word turn together with the phone (#413)
                c.save()
                val g = GlyphTurn.deg
                if (g != 0f) c.rotate(g, cx, cy)
                if (compact) {
                    Icons.draw(c, icons[i], cx, cy, minOf(Theme.dp(24f), cell * 0.46f), icon, turn = false)
                } else {
                    Icons.draw(c, icons[i], cx, cy - cell * 0.12f, minOf(Theme.dp(26f), cell * 0.4f), icon, turn = false)
                    txt.textSize = minOf(Theme.dp(11.5f), cell * 0.18f)
                    c.drawText(labels[i], cx, cy + cell * 0.30f, txt)
                }
                c.restore()
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val l = onItem
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> downItem = hitTab(e)
                MotionEvent.ACTION_CANCEL -> downItem = BarTouch.NONE
                MotionEvent.ACTION_UP -> {
                    // only on the tab the finger went down on, lifted inside the bar (#245)
                    val i = BarTouch.itemOnLift(downItem, hitTab(e), inside(e))
                    downItem = BarTouch.NONE
                    if (l != null && i != BarTouch.NONE)
                        l.onItem(this, i)
                }
            }
            return true
        }
    }
}
