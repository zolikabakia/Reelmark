package app.reelmark.camera.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import android.view.TextureView
import app.reelmark.camera.Prefs
import app.reelmark.camera.Theme
import net.sourceforge.opencamera.preview.Preview
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Draws the monitoring tools over the live preview: false colour, zebra, focus assist, frame
 *  guides, safe area, grid and the tap-to-focus marker. Called by the engine's overlay canvas.
 *
 *  Zebra comes from Open Camera's preview analysis. False colour and focus assist are Reelmark's
 *  own (focus assist since 1.1.0, #298): a small copy of the preview is read back a few times a
 *  second on a background thread (never the UI thread, #65), mapped to exposure bands and/or
 *  searched for edges in focus (PeakFilter), and stretched over the preview.
 */
class OverlayDrawer {
    private val line = Theme.stroke(Color.WHITE, 1.2f)
    private val shade = Theme.fill(0x99000000.toInt())
    private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
    private val blocky = Paint()
    private val focusP = Theme.stroke(Theme.ACCENT, 2f)
    // reused every frame: nothing is allocated while drawing (#65)
    private val src = Rect()
    private val dst = RectF()
    private val full = RectF()
    private val frame = RectF()
    private var peakFilter: PorterDuffColorFilter? = null
    // a face's rects and its box on the canvas, reused (#225)
    private val faceRects = FaceBoxes.FaceRects(IntArray(4), IntArray(4))
    private val faceBox = FloatArray(4)
    private var facesLogged = -1

    // the level (B12): gravity in the phone's own axes, smoothed (#480), set by the activity's
    // listener; the screen's rotation, the labels' turn target and the picture box's Flip and mirror,
    // set by the activity at each draw
    val gravity = app.reelmark.camera.Level.Gravity()
    val levelKnown get() = gravity.known
    @Volatile var displayRot = 0
    @Volatile var turnTarget = 0f
    @Volatile var host180 = false
    @Volatile var hostMirror = false
    private var levelLogAt = 0L

    /** The roll against the screen now (the display rotation only). */
    fun screenRoll(): Float = app.reelmark.camera.Level.roll(gravity.x, gravity.y, displayRot)

    /** The picture's horizon against the person's own horizontal (the labels' turn target), -90..90. */
    fun personRoll(): Float = app.reelmark.camera.Level.geometry(gravity.x, gravity.y, displayRot, turnTarget, host180, hostMirror).offLevel

    fun tilt(): Float = app.reelmark.camera.Level.tilt(gravity.x, gravity.y, gravity.z)
    private val levelLine = Theme.stroke(Color.WHITE, 2f)
    /** The level line's dark outline (1.4.0, #532): drawn under it, so it shows over a bright picture too. */
    private val levelOutline = Theme.stroke(0xB0000000.toInt(), 4f)
    private val levelDim = Theme.stroke(0x99FFFFFF.toInt(), 1.4f)

    // ---- the zoom while it changes (1.4.3, #555) ----
    @Volatile private var zoomText: String? = null
    @Volatile private var zoomUntil = 0L
    private val zoomPill = Theme.fill(0xC8000000.toInt())
    private val zoomPaint = Theme.text(20f, Theme.TEXT, Theme.BOLD).apply { textAlign = android.graphics.Paint.Align.CENTER }
    private val zoomBox = android.graphics.RectF()

    /** Shows [text] over the picture for a moment. */
    fun showZoom(text: String, ms: Long = 900) {
        zoomText = text
        zoomUntil = android.os.SystemClock.uptimeMillis() + ms
    }

    /** The zoom over the picture, above its middle as the person holds the phone (clear of the level and of the
     *  readouts, which lie outside the picture or along its edge), on a dark pill. */
    private fun drawZoom(c: Canvas, w: Int, h: Int) {
        val t = zoomText ?: return
        if (android.os.SystemClock.uptimeMillis() > zoomUntil) {
            zoomText = null
            return
        }
        val cx = w / 2f
        val cy = h / 2f - minOf(w, h) * 0.22f
        c.save()
        c.rotate(turnTarget, w / 2f, h / 2f)
        zoomPaint.textSize = Theme.dp(20f)   // here: the drawer is made before the screen's density is known
        val tw = zoomPaint.measureText(t)
        zoomBox.set(cx - tw / 2 - Theme.dp(14f), cy - zoomPaint.textSize * 0.95f, cx + tw / 2 + Theme.dp(14f), cy + zoomPaint.textSize * 0.55f)
        c.drawRoundRect(zoomBox, Theme.dp(12f), Theme.dp(12f), zoomPill)
        c.drawText(t, cx, cy, zoomPaint)
        c.restore()
    }

    /** The recording direction lock's mark (1.4.0, #536): the clip's up on the screen as degrees clockwise from the
     *  screen's up (null: not locked), and its words. */
    @Volatile var recLockUp: Float? = null
    @Volatile var recLockTitle = ""
    private val recLockFill = Theme.fill(Theme.ACCENT)
    private val recLockEdge = Theme.stroke(0xC0000000.toInt(), 2.5f)
    private val recLockText = Theme.text(12f, Theme.ACCENT, Theme.BOLD).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        setShadowLayer(Theme.dp(3f), 0f, 0f, 0xE0000000.toInt())
    }
    private val recLockPath = android.graphics.Path()
    private val recLockBox = android.graphics.RectF()
    private val recLockBack = Theme.fill(0xC8000000.toInt())

    /** The lock's mark: an arrow at the picture's edge in the clip's up direction, the words under it, both turned to
     *  read the clip's way up (1.4.0, #536). */
    private fun drawRecLock(c: Canvas, w: Int, h: Int) {
        val up = recLockUp ?: return
        val rad = Math.toRadians(up.toDouble())
        val ux = kotlin.math.sin(rad).toFloat()
        val uy = -kotlin.math.cos(rad).toFloat()
        val reach = (kotlin.math.abs(ux) * w + kotlin.math.abs(uy) * h) / 2f - Theme.dp(46f)
        val px = w / 2f + ux * reach
        val py = h / 2f + uy * reach
        c.save()
        c.rotate(up, px, py)
        val s = Theme.dp(11f)
        recLockPath.reset()
        recLockPath.moveTo(px, py - s)
        recLockPath.lineTo(px + s, py + s * 0.6f)
        recLockPath.lineTo(px - s, py + s * 0.6f)
        recLockPath.close()
        recLockFill.color = Theme.ACCENT
        c.drawPath(recLockPath, recLockEdge)
        c.drawPath(recLockPath, recLockFill)
        // the words on a dark pill, readable over any picture
        val ty = py + s * 0.6f + Theme.dp(17f)
        val tw = recLockText.measureText(recLockTitle)
        recLockBox.set(px - tw / 2 - Theme.dp(7f), ty - recLockText.textSize - Theme.dp(2f), px + tw / 2 + Theme.dp(7f), ty + Theme.dp(5f))
        c.drawRoundRect(recLockBox, Theme.dp(9f), Theme.dp(9f), recLockBack)
        c.drawText(recLockTitle, px, ty, recLockText)
        c.restore()
    }

    /** A level line [x0], [y0] to [x1], [y1] with its outline under it (1.4.0, #532). */
    private fun levelSeg(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        c.drawLine(x0, y0, x1, y1, levelOutline)
        c.drawLine(x0, y0, x1, y1, levelLine)
    }
    private val levelFill = Theme.fill(Theme.ACCENT)

    /** Full screen with the surroundings dimmed (1.1.0, #300): the recorded frame's shape (width /
     *  height) in the picture; outside it the picture is dimmed. 0 = off. */
    @Volatile var surroundRatio = 0f
    private val surroundShade = Theme.fill(0x8C000000.toInt())
    private val surroundRect = RectF()

    /** The Photo mode's countdown or progress, drawn large in the middle (#273); null for none. */
    @Volatile var banner: String? = null
    private val bannerText = Theme.text(64f, Color.WHITE, Theme.BOLD).apply {
        textAlign = android.graphics.Paint.Align.CENTER
        setShadowLayer(Theme.dp(4f), 0f, 0f, 0xAA000000.toInt())
    }

    private fun drawBanner(c: Canvas, w: Int, h: Int) {
        val t = banner ?: return
        bannerText.textSize = minOf(Theme.dp(64f), minOf(w, h) * 0.22f)
        // upright to the person, as the controls (1.2.2)
        c.save()
        c.rotate(turnTarget, w / 2f, h / 2f)
        c.drawText(t, w / 2f, h / 2f + bannerText.textSize * 0.35f, bannerText)
        c.restore()
    }

    // the tap marker and the AE/AF lock label (B11)
    @Volatile private var tapX = 0f
    @Volatile private var tapY = 0f
    @Volatile private var tapUptime = -TAP_MARK_MS
    @Volatile private var lockLabel: String? = null
    private val lockText = Theme.text(13f, Theme.ACCENT_INK, Theme.BOLD)
    private val lockBg = Theme.fill(Theme.ACCENT)

    /** Debug test hook (level_log, #480): how often the level's drawing is logged (ms; 0 never). */
    @Volatile var levelLogEvery = 0L

    /** The level (B12), centred on the visible picture, in the style chosen: drawn in the picture
     *  box's own coordinates from Level.geometry (1.2.1, #482, #483), its marks along the person's
     *  horizontal as the labels turn (#435), the horizon where it lies in the picture. */
    private fun drawLevel(c: Canvas, w: Int, h: Int) {
        val style = app.reelmark.camera.Level.Style.of(Prefs.str(Prefs.LEVEL_STYLE))
        // the Monitoring tools' quick toggle turns it off without losing the style (0.5.1)
        if (style == app.reelmark.camera.Level.Style.OFF || !Prefs.bool(Prefs.LEVEL_ON) || !levelKnown) return
        val cx = w / 2f
        val cy = h / 2f
        // measured and drawn in the same turn (#480): the controls' turn now (1.2.2: they turn whole,
        // at once), the screen's rotation now
        val g = turnTarget
        val geo = app.reelmark.camera.Level.geometry(gravity.x, gravity.y, displayRot, g, host180, hostMirror)
        val tilt = tilt()
        val flat = app.reelmark.camera.Level.flat(tilt)
        val level = app.reelmark.camera.Level.isLevel(geo.offLevel)
        val ln = geo.line
        val u = geo.u
        val v = geo.v
        if (net.sourceforge.opencamera.BuildConfig.DEBUG && levelLogEvery > 0) {
            val now = android.os.SystemClock.uptimeMillis()
            if (now - levelLogAt >= levelLogEvery) {
                levelLogAt = now
                // what reaches the screen, for a check against a physical model (build/r34_levelsweep.py):
                // the line's angle, where the bubble sits and where the tilt bar moves, on the screen
                val lineDeg = Math.toDegrees(kotlin.math.atan2(ln[1].toDouble(), ln[0].toDouble())).toFloat()
                val bub = app.reelmark.camera.Level.toBox(u[0] * geo.raised, u[1] * geo.raised, host180, hostMirror)   // its own inverse
                val down = app.reelmark.camera.Level.toBox(v[0], v[1], host180, hostMirror)
                android.util.Log.i("Reelmark", String.format(java.util.Locale.US,
                        "level (#482): line on screen %.1f, bubble on screen %.3f,%.3f, tilt down on screen %.3f,%.3f, turn %.1f of %.1f, display %d, flip %b, mirror %b, level %b",
                        app.reelmark.camera.Level.boxToScreen(lineDeg, host180, hostMirror), bub[0], bub[1], down[0], down[1],
                        g, turnTarget, displayRot, host180, hostMirror, level))
            }
        }
        // the colour and strength chosen, with a dark outline (1.4.0, #532: a 2 dp white or amber line was lost over the
        // picture)
        val look = app.reelmark.camera.LayoutRules.levelLook(Prefs.str(Prefs.LEVEL_COLOUR), Prefs.str(Prefs.LEVEL_WEIGHT), level, Theme.ACCENT)
        levelLine.color = look.first
        levelLine.strokeWidth = Theme.dp(look.second) * Theme.strokeScale
        levelOutline.strokeWidth = levelLine.strokeWidth + 2 * Theme.dp(look.third)
        levelLine.clearShadowLayer()
        when (style) {
            app.reelmark.camera.Level.Style.HORIZON, app.reelmark.camera.Level.Style.HORIZON_TILT -> {
                if (!flat) {
                    // the horizon where it lies in the picture (#482), the fixed marks at the ends of the
                    // person's horizontal
                    val half = minOf(w, h) * 0.28f
                    val dx = ln[0] * half
                    val dy = ln[1] * half
                    levelSeg(c, cx - dx, cy - dy, cx - dx * 0.15f, cy - dy * 0.15f)
                    levelSeg(c, cx + dx * 0.15f, cy + dy * 0.15f, cx + dx, cy + dy)
                    val m0 = half - Theme.dp(4f)
                    val m1 = half + Theme.dp(10f)
                    c.drawLine(cx - u[0] * m1, cy - u[1] * m1, cx - u[0] * m0, cy - u[1] * m0, levelDim)
                    c.drawLine(cx + u[0] * m0, cy + u[1] * m0, cx + u[0] * m1, cy + u[1] * m1, levelDim)
                }
                if (style == app.reelmark.camera.Level.Style.HORIZON_TILT || flat) {
                    // tilt: a short bar that moves along the person's up and down (#483: not flipped by Flip)
                    val off = (tilt.coerceIn(-30f, 30f) / 30f) * minOf(w, h) * 0.2f
                    val bx = cx + v[0] * off
                    val by = cy + v[1] * off
                    val k = Theme.dp(14f)
                    levelLine.color = app.reelmark.camera.LayoutRules.levelLook(Prefs.str(Prefs.LEVEL_COLOUR), Prefs.str(Prefs.LEVEL_WEIGHT),
                            app.reelmark.camera.Level.isLevel(tilt), Theme.ACCENT).first
                    levelSeg(c, bx - u[0] * k, by - u[1] * k, bx + u[0] * k, by + u[1] * k)
                    c.drawCircle(cx, cy, Theme.dp(3f), levelDim)
                }
            }
            app.reelmark.camera.Level.Style.BUBBLE -> {
                val r = Theme.dp(34f)
                c.drawCircle(cx, cy, r, levelDim)
                c.drawCircle(cx, cy, Theme.dp(6f), levelDim)
                // to the raised side and to the back, on the screen whatever Flip and the mirror (#483)
                val t = tilt.coerceIn(-30f, 30f) / 30f
                var ox = (u[0] * geo.raised + v[0] * t) * r
                var oy = (u[1] * geo.raised + v[1] * t) * r
                val len = kotlin.math.sqrt(ox * ox + oy * oy)
                if (len > r) { ox *= r / len; oy *= r / len }
                levelFill.color = if (level && app.reelmark.camera.Level.isLevel(tilt)) Theme.ACCENT else 0xCCFFFFFF.toInt()
                c.drawCircle(cx + ox, cy + oy, Theme.dp(7f), levelFill)
            }
            app.reelmark.camera.Level.Style.TICKS -> if (!flat) {
                // marks where the horizon meets the person's left and right edges, fixed marks there
                val len = Theme.dp(26f)
                val reach = (kotlin.math.abs(u[0]) * w + kotlin.math.abs(u[1]) * h) / 2f - len
                val along = ln[0] * u[0] + ln[1] * u[1]
                val t = if (kotlin.math.abs(along) > 0.2f) reach / along else reach * 5f
                for (sgn in floatArrayOf(-1f, 1f)) {
                    val px = cx + ln[0] * t * sgn
                    val py = cy + ln[1] * t * sgn
                    // kept within a third of the picture across the horizontal
                    val across = (px - cx) * v[0] + (py - cy) * v[1]
                    val lim = (kotlin.math.abs(v[0]) * w + kotlin.math.abs(v[1]) * h) / 3f
                    val cl = across.coerceIn(-lim, lim) - across
                    val qx = px + v[0] * cl
                    val qy = py + v[1] * cl
                    levelSeg(c, qx - u[0] * len * 0.5f, qy - u[1] * len * 0.5f, qx + u[0] * len * 0.5f, qy + u[1] * len * 0.5f)
                    val ex = cx + u[0] * (reach + len * 0.75f) * sgn
                    val ey = cy + u[1] * (reach + len * 0.75f) * sgn
                    c.drawLine(ex - u[0] * len * 0.25f, ey - u[1] * len * 0.25f, ex + u[0] * len * 0.25f, ey + u[1] * len * 0.25f, levelDim)
                }
            }
            else -> Unit
        }
    }

    /** A tap on the picture at ([x], [y]) in the preview view's pixels: a marker for a moment. */
    fun markTap(x: Float, y: Float) {
        tapX = x
        tapY = y
        tapUptime = android.os.SystemClock.uptimeMillis()
    }

    /** Focus and exposure locked by a long press at ([x], [y]): the marker stays, with [label]. */
    fun setLock(x: Float, y: Float, label: String) {
        tapX = x
        tapY = y
        lockLabel = label
    }

    fun clearLock() {
        lockLabel = null
        tapUptime = -TAP_MARK_MS
    }
    private val testRect = RectF()
    private var peakFilterColor = 0

    private var thread: HandlerThread? = null
    private var worker: Handler? = null
    private val ui = Handler(Looper.getMainLooper())
    @Volatile private var falseColor: Bitmap? = null
    private var falseRunning = false
    private var preview: Preview? = null
    private var pixels = IntArray(0)
    private val spare = arrayOfNulls<Bitmap>(2)
    private var next = 0
    @Volatile private var processing = false

    fun attach(p: Preview) {
        preview = p
    }

    /** [w] x [h] is the visible part of the picture (the canvas is already moved to its corner);
     *  the camera image itself is [fullW] x [fullH] starting at (-[offX], -[offY]). */
    fun draw(c: Canvas, w: Int, h: Int, offX: Float, offY: Float, fullW: Int, fullH: Int) {
        val p = preview ?: return
        full.set(-offX, -offY, fullW - offX, fullH - offY)
        readTransform(p)
        // false colour replaces the picture, so it goes first
        if (Prefs.bool(Prefs.T_FALSE)) {
            falseColor?.let { drawCopy(c, it, blocky, 0f, 0f) }
        }
        if (Prefs.bool(Prefs.T_ZEBRA))
            p.zebraStripesBitmap?.let {
                src.set(0, 0, it.width, it.height)
                c.drawBitmap(it, src, full, bmp)
            }
        // focus assist: Reelmark's own edges (#298), from the same background copy as false colour
        val peakOn = Prefs.bool(Prefs.T_PEAK)
        val ours = peakOn && !enginePeakingForTest
        if (ours || Prefs.bool(Prefs.T_FALSE)) startAnalysis() else stopAnalysis()
        val peak = if (!peakOn) null else if (enginePeakingForTest) p.focusPeakingBitmap else peakMask
        if (peak != null) {
            val pc = colorOf(Prefs.str(Prefs.PEAK_COLOR))
            val filter = peakFilter?.takeIf { peakFilterColor == pc }
                    ?: PorterDuffColorFilter(pc, PorterDuff.Mode.SRC_IN).also {
                        peakFilter = it
                        peakFilterColor = pc
                    }
            bmp.colorFilter = filter
            // the engine's own mask is already turned to the screen; Reelmark's copy goes through
            // the preview's transform (#382)
            val turn = peak !== p.focusPeakingBitmap
            if (Prefs.str(Prefs.PEAK_STYLE) == "lines") {
                // thick lines: the edge image stamped around a small circle
                val r = Theme.dp(1.6f)
                for (i in 0 until 6) {
                    val ang = PI * 2 * i / 6
                    val dx = cos(ang).toFloat() * r
                    val dy = sin(ang).toFloat() * r
                    if (turn) drawCopy(c, peak, bmp, dx, dy)
                    else {
                        src.set(0, 0, peak.width, peak.height)
                        dst.set(full)
                        dst.offset(dx, dy)
                        c.drawBitmap(peak, src, dst, bmp)
                    }
                }
            }
            if (turn) drawCopy(c, peak, bmp, 0f, 0f)
            else {
                src.set(0, 0, peak.width, peak.height)
                c.drawBitmap(peak, src, full, bmp)
            }
            bmp.colorFilter = null
        }

        // the surroundings outside the recorded frame, dimmed (#300): the frame is the largest box
        // of its shape in the camera picture, which fills the screen
        val sr = surroundRatio
        if (sr > 0f) {
            fit(full.width().toInt(), full.height().toInt(), sr, surroundRect)
            surroundRect.offset(full.left, full.top)
            c.drawRect(0f, 0f, w.toFloat(), maxOf(0f, surroundRect.top), surroundShade)
            c.drawRect(0f, minOf(h.toFloat(), surroundRect.bottom), w.toFloat(), h.toFloat(), surroundShade)
            c.drawRect(0f, surroundRect.top, maxOf(0f, surroundRect.left), surroundRect.bottom, surroundShade)
            c.drawRect(minOf(w.toFloat(), surroundRect.right), surroundRect.top, w.toFloat(), surroundRect.bottom, surroundShade)
        }

        val opacity = Prefs.integer(Prefs.GUIDE_OPACITY)
        line.color = colorOf(Prefs.str(Prefs.GUIDE_COLOR))
        line.alpha = maxOf(64, opacity * 255 / 100)

        frame.set(0f, 0f, w.toFloat(), h.toFloat())
        if (Prefs.bool(Prefs.T_GUIDES)) {
            // the custom ratio as frame lines too (1.3.1, #494), whatever the frame recorded
            val r = app.reelmark.camera.AspectRules.guideRatio(Prefs.str(Prefs.T_GUIDE_RATIO), Prefs.str(Prefs.VIDEO_FRAME_CUSTOM))
            fit(w, h, r, frame)
            shade.alpha = opacity * 255 / 100
            c.drawRect(0f, 0f, w.toFloat(), frame.top, shade)
            c.drawRect(0f, frame.bottom, w.toFloat(), h.toFloat(), shade)
            c.drawRect(0f, frame.top, frame.left, frame.bottom, shade)
            c.drawRect(frame.right, frame.top, w.toFloat(), frame.bottom, shade)
            c.drawRect(frame, line)
        }
        if (Prefs.bool(Prefs.T_SAFE)) {
            val pct = Prefs.integer(Prefs.T_SAFE_PCT) / 100f
            val iw = frame.width() * pct
            val ih = frame.height() * pct
            c.drawRect(frame.centerX() - iw / 2, frame.centerY() - ih / 2, frame.centerX() + iw / 2, frame.centerY() + ih / 2, line)
        }
        if (Prefs.bool(Prefs.T_GRID)) {
            when (Prefs.str(Prefs.T_GRID_KIND)) {
                "cross" -> {
                    val cx = frame.centerX()
                    val cy = frame.centerY()
                    val s = Theme.dp(14f)
                    c.drawLine(cx - s, cy, cx + s, cy, line)
                    c.drawLine(cx, cy - s, cx, cy + s, line)
                }
                "dot" -> c.drawCircle(frame.centerX(), frame.centerY(), Theme.dp(3f), line)
                "quarters" -> for (i in 1..3) {
                    val x = frame.left + frame.width() * i / 4f
                    val y = frame.top + frame.height() * i / 4f
                    c.drawLine(x, frame.top, x, frame.bottom, line)
                    c.drawLine(frame.left, y, frame.right, y, line)
                }
                "golden" -> for (f in floatArrayOf(0.382f, 0.618f)) {
                    val x = frame.left + frame.width() * f
                    val y = frame.top + frame.height() * f
                    c.drawLine(x, frame.top, x, frame.bottom, line)
                    c.drawLine(frame.left, y, frame.right, y, line)
                }
                "diagonal" -> {
                    c.drawLine(frame.left, frame.top, frame.right, frame.bottom, line)
                    c.drawLine(frame.right, frame.top, frame.left, frame.bottom, line)
                }
                else -> for (i in 1..2) {
                    val x = frame.left + frame.width() * i / 3f
                    val y = frame.top + frame.height() * i / 3f
                    c.drawLine(x, frame.top, x, frame.bottom, line)
                    c.drawLine(frame.left, y, frame.right, y, line)
                }
            }
        }
        // detected faces (Settings > Face detection, where the lens offers it): the engine maps
        // each face into the view (face.temp) when they are asked for; drawn from that, not from
        // the camera's -1000..1000 rect (#225)
        if (Prefs.bool(Prefs.FACES)) {
            val faces = p.facesDetected   // maps each face into the view (face.temp)
            var n = 0
            fun drawFace() {
                val b = FaceBoxes.onCanvas(faceRects, offX, offY, faceBox, fullW.toFloat(), fullH.toFloat(), app.reelmark.camera.DigitalZoom.factor)
                focusP.color = Theme.TEXT
                c.drawRect(b[0], b[1], b[2], b[3], focusP)
                n++
            }
            faces?.forEach { f ->
                val r = f.rect ?: return@forEach
                val t = f.temp
                faceRects.camera[0] = r.left; faceRects.camera[1] = r.top; faceRects.camera[2] = r.right; faceRects.camera[3] = r.bottom
                faceRects.view[0] = t.left; faceRects.view[1] = t.top; faceRects.view[2] = t.right; faceRects.view[3] = t.bottom
                drawFace()
            }
            // debug test hook (test_faces): a face in the middle of the picture and one at the
            // camera's right edge, mapped by the engine's own camera-to-preview matrix as
            // getFacesDetected() maps real ones; the emulator's scene has no faces (#225)
            if (testFacesForTest) for (cam in TEST_FACES) {
                testRect.set(cam[0].toFloat(), cam[1].toFloat(), cam[2].toFloat(), cam[3].toFloat())
                p.cameraToPreviewMatrix.mapRect(testRect)
                cam.copyInto(faceRects.camera)
                faceRects.view[0] = testRect.left.toInt(); faceRects.view[1] = testRect.top.toInt()
                faceRects.view[2] = testRect.right.toInt(); faceRects.view[3] = testRect.bottom.toInt()
                drawFace()
            }
            // said in the log when the number of faces changes (the emulator check of #225)
            if (n != facesLogged && p.cameraController != null) {   // mapped once the camera is open
                facesLogged = n
                if (n > 0)
                    Log.i("Reelmark", "faces: $n, first camera ${faceRects.camera.joinToString(",")} drawn at " +
                            faceBox.joinToString(",") { it.toInt().toString() } + " on a ${w}x$h canvas")
            }
        }
        drawLevel(c, w, h)
        drawRecLock(c, w, h)
        drawZoom(c, w, h)
        drawBanner(c, w, h)
        // the tap marker (B11): drawn where the finger touched, for a moment, or held with its label
        // while focus and exposure are locked; its colour follows the focus (waiting, failed, found)
        val lock = lockLabel
        val sinceTap = android.os.SystemClock.uptimeMillis() - tapUptime
        if (lock != null || sinceTap in 0 until TAP_MARK_MS) {
            val s = Theme.dp(30f)
            val fx = tapX - offX
            val fy = tapY - offY
            focusP.color = when {
                lock != null -> Theme.ACCENT
                p.isFocusRecentFailure -> Theme.REC
                p.isFocusWaiting -> Theme.TEXT
                else -> Theme.ACCENT
            }
            c.drawRect(fx - s, fy - s, fx + s, fy + s, focusP)
            val tick = s * 0.35f
            c.drawLine(fx, fy - s, fx, fy - s + tick, focusP)
            c.drawLine(fx, fy + s, fx, fy + s - tick, focusP)
            c.drawLine(fx - s, fy, fx - s + tick, fy, focusP)
            c.drawLine(fx + s, fy, fx + s - tick, fy, focusP)
            if (lock != null) {
                lockText.textSize = Theme.dp(13f)
                val tw = lockText.measureText(lock) + Theme.dp(12f)
                val ty = fy - s - Theme.dp(8f)
                lockBg.color = Theme.ACCENT
                // above the marker as the person holds the phone (1.2.2)
                c.save()
                c.rotate(turnTarget, fx, fy)
                c.drawRoundRect(fx - tw / 2, ty - Theme.dp(20f), fx + tw / 2, ty, Theme.dp(4f), Theme.dp(4f), lockBg)
                c.drawText(lock, fx - tw / 2 + Theme.dp(6f), ty - Theme.dp(6f), lockText)
                c.restore()
            }
        }
    }

    // ---- false colour and focus assist (#298, #65) ----

    /** The preview's transform and size, read on the UI thread each frame (#382): the copy is the
     *  untransformed content, drawn back through this. */
    private val viewT = android.graphics.Matrix()
    private val drawM = android.graphics.Matrix()
    private val mv = FloatArray(9)
    private val lastMv = FloatArray(9)
    private val shown = RectF()
    private var viewW = 0
    private var viewH = 0
    /** The copies' sizes in the content's shape as shown (#383), for the analysis thread. */
    @Volatile private var peakW = PEAK_W
    @Volatile private var peakH = PEAK_H
    @Volatile private var falseW = FALSE_LONG
    @Volatile private var falseH = FALSE_LONG * 9 / 16

    private fun readTransform(p: Preview) {
        val tv = p.view as? TextureView ?: return
        if (tv.width <= 0 || tv.height <= 0) return
        tv.getTransform(viewT)
        viewT.getValues(mv)
        if (tv.width == viewW && tv.height == viewH && mv.contentEquals(lastMv)) return
        viewW = tv.width
        viewH = tv.height
        mv.copyInto(lastMv)
        shown.set(0f, 0f, viewW.toFloat(), viewH.toFloat())
        viewT.mapRect(shown)
        val q = AnalysisRules.quarterTurn(mv)
        val ps = AnalysisRules.copySize(shown.width(), shown.height(), q, PEAK_W)
        val fs = AnalysisRules.copySize(shown.width(), shown.height(), q, FALSE_LONG)
        peakW = ps[0]
        peakH = ps[1]
        falseW = fs[0]
        falseH = fs[1]
        Log.i("Reelmark", "analysis copy ${ps[0]}x${ps[1]} (focus assist), ${fs[0]}x${fs[1]} (false colour) for a ${viewW}x$viewH preview" +
                if (q) ", turned a quarter by its transform (#382)" else "")
    }

    /** Draws a copy of the content (any size) where the preview shows it: stretched to the view,
     *  through the view's transform, onto the overlay canvas, moved by ([dx], [dy]) (#382). */
    private fun drawCopy(c: Canvas, b: Bitmap, paint: Paint, dx: Float, dy: Float) {
        if (viewW <= 0 || viewH <= 0) {
            src.set(0, 0, b.width, b.height)
            dst.set(full)
            dst.offset(dx, dy)
            c.drawBitmap(b, src, dst, paint)
            return
        }
        drawM.setScale(viewW / b.width.toFloat(), viewH / b.height.toFloat())
        drawM.postConcat(viewT)
        drawM.postScale(full.width() / viewW, full.height() / viewH)
        drawM.postTranslate(full.left + dx, full.top + dy)
        c.drawBitmap(b, drawM, paint)
    }

    /** The app went to the background (#384): the copies stop; the next draw starts them again. */
    fun pause() = stopAnalysis()

    /** The edges in focus as a white mask (alpha), stretched over the picture and coloured when drawn. */
    @Volatile private var peakMask: Bitmap? = null
    private val loop = AnalysisRules.Loop()
    private val falseSpare = arrayOfNulls<Bitmap>(2)
    private val peakSpare = arrayOfNulls<Bitmap>(2)
    private var falseNext = 0
    private var peakNext = 0
    private var grabBmp: Bitmap? = null
    private var luma = IntArray(0)
    private var edges = ByteArray(0)
    private var mask = IntArray(0)
    private var work: PeakFilter.Work? = null
    private var timedNs = 0L
    private var timedRuns = 0

    private fun startAnalysis() {
        val g = loop.start() ?: return
        if (thread == null) {
            val t = HandlerThread("rm-analysis").apply { start() }
            thread = t
            worker = Handler(t.looper)
        }
        // one loop only (#385): anything queued from an earlier one goes first
        worker?.removeCallbacksAndMessages(null)
        worker?.post(Grab(g))
    }

    private fun stopAnalysis() {
        if (!loop.running)
            return
        loop.stop()
        worker?.removeCallbacksAndMessages(null)
        falseColor = null
        peakMask = null
    }

    /** On the analysis thread: the preview read back small (TextureView.getBitmap off the UI
     *  thread, as the engine's own analysis does, #65), then false colour and/or focus assist.
     *  A copy of an ended loop publishes nothing and doesn't post itself again (#385). */
    private inner class Grab(private val gen: Int) : Runnable {
        override fun run() {
            if (!loop.current(gen))
                return
            val t0 = System.nanoTime()
            val v = preview?.view as? TextureView
            val peakOn = Prefs.bool(Prefs.T_PEAK) && !enginePeakingForTest
            val falseOn = Prefs.bool(Prefs.T_FALSE)
            // focus assist needs some detail; false colour alone reads exposure bands from less;
            // both in the picture's own shape as shown (#383)
            val gw = if (peakOn) peakW else falseW
            val gh = if (peakOn) peakH else falseH
            if (v != null && v.isAvailable) {
                val into = grabBmp?.takeIf { it.width == gw && it.height == gh && !it.isRecycled }
                        ?: Bitmap.createBitmap(gw, gh, Bitmap.Config.ARGB_8888).also { grabBmp = it }
                val got: Bitmap? = try {
                    v.getBitmap(into)
                } catch (e: RuntimeException) {
                    null   // the surface went away meanwhile
                }
                if (got != null) {
                    // the same signal the histogram and zebras measure: RM Log or the LUT's look
                    Preview.preview_bitmap_filter?.apply(got)
                    analyse(got, peakOn, falseOn, gen)
                }
            }
            if (net.sourceforge.opencamera.BuildConfig.DEBUG) {
                timedNs += System.nanoTime() - t0
                if (++timedRuns == 50) {
                    Log.i("Reelmark", String.format(java.util.Locale.US, "analysis (%s%s): %.2f ms average over 50 copies, off the UI thread",
                            if (peakOn) "focus assist" else "", if (falseOn) (if (peakOn) " + " else "") + "false colour" else "", timedNs / 50e6))
                    timedNs = 0
                    timedRuns = 0
                }
            }
            if (loop.current(gen))
                worker?.postDelayed(this, if (peakOn) 120 else 150)
        }
    }

    private fun analyse(b: Bitmap, peakOn: Boolean, falseOn: Boolean, gen: Int) {
        val w = b.width
        val h = b.height
        if (pixels.size != w * h) {
            pixels = IntArray(w * h)
            luma = IntArray(w * h)
            edges = ByteArray(w * h)
        }
        b.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) luma[i] = PeakFilter.luma(pixels[i])
        if (peakOn) {
            val k = work?.takeIf { it.w == w && it.h == h } ?: PeakFilter.Work(w, h).also { work = it }
            PeakFilter.edges(luma, w, h, Prefs.integer(Prefs.PEAK_SENS), edges, k)
            val out = peakSpare[peakNext]?.takeIf { it.width == w && it.height == h && !it.isRecycled }
                    ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { peakSpare[peakNext] = it }
            peakNext = 1 - peakNext
            if (mask.size != w * h) mask = IntArray(w * h)
            for (i in mask.indices) mask[i] = if (edges[i].toInt() != 0) -1 else 0
            out.setPixels(mask, 0, w, 0, 0, w, h)
            loop.publish(gen) { peakMask = out }   // checked and written as one step (#406)
        } else peakMask = null
        if (falseOn) {
            val out = falseSpare[falseNext]?.takeIf { it.width == w && it.height == h && !it.isRecycled }
                    ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { falseSpare[falseNext] = it }
            falseNext = 1 - falseNext
            for (i in pixels.indices) pixels[i] = band(luma[i] * 100 / 255, luma[i])
            out.setPixels(pixels, 0, w, 0, 0, w, h)
            loop.publish(gen) { falseColor = out }
        } else falseColor = null
    }

    fun release() {
        stopAnalysis()
        thread?.quitSafely()
        thread = null
    }

    companion object {
        /** How long a tap's marker stays on the picture. */
        const val TAP_MARK_MS = 1500L

        /** The focus-assist copy's long side: enough detail for edges, cheap enough at 8 copies a
         *  second; the short side follows the picture's shape (#383). */
        const val PEAK_W = 480
        const val PEAK_H = 270
        /** The false-colour copy's long side. */
        const val FALSE_LONG = 192

        /** Debug test hook (engine_peaking): the engine's focus peaking as before 1.1.0, for the
         *  before/after measurement of #298. */
        @Volatile var enginePeakingForTest = false

        /** Debug test hook (test_faces): two test faces drawn as detected ones (#225). */
        @Volatile var testFacesForTest = false

        /** The test faces in the camera's -1000..1000 coordinates: the middle, and the right edge. */
        private val TEST_FACES = arrayOf(intArrayOf(-150, -200, 150, 200), intArrayOf(700, -100, 1000, 100))

        fun colorOf(name: String): Int = when (name) {
            "black" -> Color.BLACK
            "red" -> 0xFFFF3B30.toInt()
            "green" -> 0xFF34C759.toInt()
            "blue" -> 0xFF3D8BFF.toInt()
            "yellow" -> 0xFFFFE53B.toInt()
            "cyan" -> 0xFF3BE8FF.toInt()
            "magenta" -> 0xFFFF3BD8.toInt()
            "orange" -> 0xFFFF8A1F.toInt()
            "amber" -> Theme.ACCENT
            else -> Color.WHITE
        }

        /** Largest rectangle of [ratio] (width / height) centred in [w] x [h], into [out]. */
        internal fun fit(w: Int, h: Int, ratio: Float, out: RectF) {
            var fw = w.toFloat()
            var fh = w / ratio
            if (fh > h) {
                fh = h.toFloat()
                fw = h * ratio
            }
            out.set((w - fw) / 2, (h - fh) / 2, (w + fw) / 2, (h + fh) / 2)
        }

        /** Exposure bands (percent of full scale) to colours; mid-tones stay grey. */
        internal fun band(pct: Int, y: Int): Int = when {
            pct < 3 -> 0xFF6A1FB0.toInt()            // crushed blacks: violet
            pct < 10 -> 0xFF2160E0.toInt()           // deep shadow: blue
            pct < 20 -> 0xFF1C9AA8.toInt()           // shadow: teal
            pct in 38..46 -> 0xFF3DBE4A.toInt()      // middle grey: green
            pct in 58..66 -> 0xFFF08CB4.toInt()      // a stop over grey: pink
            pct > 97 -> 0xFFE8302A.toInt()           // clipped: red
            pct > 90 -> 0xFFF2D43C.toInt()           // near clipping: yellow
            else -> {
                val g = y * 200 / 255 + 20
                (0xFF000000.toInt()) or (g shl 16) or (g shl 8) or g
            }
        }
    }
}
