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
 *  Zebra and focus-assist images come from Open Camera's preview analysis. False colour is
 *  Reelmark's own: a small copy of the preview is taken a few times a second, mapped to exposure
 *  bands on a background thread, and stretched over the preview.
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
        // false colour replaces the picture, so it goes first
        if (Prefs.bool(Prefs.T_FALSE)) {
            startFalseColor()
            falseColor?.let {
                src.set(0, 0, it.width, it.height)
                c.drawBitmap(it, src, full, blocky)
            }
        } else {
            stopFalseColor()
        }
        if (Prefs.bool(Prefs.T_ZEBRA))
            p.zebraStripesBitmap?.let {
                src.set(0, 0, it.width, it.height)
                c.drawBitmap(it, src, full, bmp)
            }
        val peak = if (Prefs.bool(Prefs.T_PEAK)) p.focusPeakingBitmap else null
        if (peak != null) {
            val pc = colorOf(Prefs.str(Prefs.PEAK_COLOR))
            val filter = peakFilter?.takeIf { peakFilterColor == pc }
                    ?: PorterDuffColorFilter(pc, PorterDuff.Mode.SRC_IN).also {
                        peakFilter = it
                        peakFilterColor = pc
                    }
            bmp.colorFilter = filter
            src.set(0, 0, peak.width, peak.height)
            if (Prefs.str(Prefs.PEAK_STYLE) == "lines") {
                // thick lines: the edge image stamped around a small circle
                val r = Theme.dp(1.6f)
                for (i in 0 until 6) {
                    val ang = PI * 2 * i / 6
                    dst.set(full)
                    dst.offset(cos(ang).toFloat() * r, sin(ang).toFloat() * r)
                    c.drawBitmap(peak, src, dst, bmp)
                }
            }
            c.drawBitmap(peak, src, full, bmp)
            bmp.colorFilter = null
        }

        val opacity = Prefs.integer(Prefs.GUIDE_OPACITY)
        line.color = colorOf(Prefs.str(Prefs.GUIDE_COLOR))
        line.alpha = maxOf(64, opacity * 255 / 100)

        frame.set(0f, 0f, w.toFloat(), h.toFloat())
        if (Prefs.bool(Prefs.T_GUIDES)) {
            fit(w, h, Prefs.str(Prefs.T_GUIDE_RATIO).toFloatOrNull() ?: 2.39f, frame)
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
                val b = FaceBoxes.onCanvas(faceRects, offX, offY, faceBox)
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
        if (p.hasFocusArea()) {
            p.focusPos?.let { pos ->
                val s = Theme.dp(28f)
                val fx = pos.first - offX
                val fy = pos.second - offY
                focusP.color = when {
                    p.isFocusRecentFailure -> Theme.REC
                    p.isFocusWaiting -> Theme.TEXT
                    else -> Theme.ACCENT
                }
                c.drawRect(fx - s, fy - s, fx + s, fy + s, focusP)
            }
        }
    }

    // ---- false colour ----

    private fun startFalseColor() {
        if (falseRunning)
            return
        falseRunning = true
        if (thread == null) {
            val t = HandlerThread("falsecolor").apply { start() }
            thread = t
            worker = Handler(t.looper)
        }
        ui.post(grab)
    }

    private fun stopFalseColor() {
        if (!falseRunning)
            return
        falseRunning = false
        ui.removeCallbacks(grab)
        falseColor = null
    }

    private val grab: Runnable = object : Runnable {
        override fun run() {
            if (!falseRunning)
                return
            val v = preview?.view as? TextureView
            if (v != null && !processing && v.isAvailable) {
                // small copy into one of two reused bitmaps (no allocation per grab, #65): false
                // colour reads as exposure bands, detail isn't needed. A grab is skipped while the
                // previous one is still being processed.
                val into = spare[next]?.takeUnless { it.isRecycled }
                        ?: Bitmap.createBitmap(192, 108, Bitmap.Config.ARGB_8888).also { spare[next] = it }
                next = 1 - next
                val small: Bitmap? = v.getBitmap(into)
                if (small != null) {
                    processing = true
                    worker?.post {
                        // the same signal the histogram and zebras measure: RM Log or the LUT's look
                        Preview.preview_bitmap_filter?.apply(small)
                        process(small)
                        processing = false
                    }
                }
            }
            ui.postDelayed(this, 150)
        }
    }

    private fun process(b: Bitmap) {
        val w = b.width
        val h = b.height
        if (pixels.size != w * h)
            pixels = IntArray(w * h)
        b.getPixels(pixels, 0, w, 0, 0, w, h)
        for (i in pixels.indices) {
            val p = pixels[i]
            val y = (((p shr 16) and 0xFF) * 54 + ((p shr 8) and 0xFF) * 183 + (p and 0xFF) * 19) shr 8
            pixels[i] = band(y * 100 / 255, y)
        }
        b.setPixels(pixels, 0, w, 0, 0, w, h)
        falseColor = b
    }

    fun release() {
        stopFalseColor()
        thread?.quitSafely()
        thread = null
    }

    companion object {
        /** Debug test hook (test_faces): two test faces drawn as detected ones (#225). */
        @Volatile var testFacesForTest = false

        /** The test faces in the camera's -1000..1000 coordinates: the middle, and the right edge. */
        private val TEST_FACES = arrayOf(intArrayOf(-150, -200, 150, 200), intArrayOf(700, -100, 1000, 100))

        fun colorOf(name: String): Int = when (name) {
            "black" -> Color.BLACK
            "red" -> 0xFFFF3B30.toInt()
            "green" -> 0xFF34C759.toInt()
            "blue" -> 0xFF3D8BFF.toInt()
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
