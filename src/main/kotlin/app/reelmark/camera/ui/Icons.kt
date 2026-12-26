package app.reelmark.camera.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Reelmark's own line icons, drawn on a 24-unit grid with the caller's stroke paint.
 *  Drawn on the canvas (no bitmaps), so they are sharp at any density. UI thread only.
 */
object Icons {
    const val SLATE = 1
    const val ZOOM = 2
    const val STAB = 3
    const val EXPOSURE = 4
    const val FOCUS = 5
    const val TOOLS = 6
    const val FALSE_COLOR = 7
    const val SAFE = 8
    const val GUIDES = 9
    const val GRID = 10
    const val PEAK = 11
    const val ZEBRA = 12
    const val LOCK = 13
    const val CAMERA = 14
    const val MEDIA = 15
    const val SETTINGS = 16
    const val BACK = 17
    const val LEFT = 18
    const val RIGHT = 19
    const val CHECK = 20
    const val STORAGE = 21
    const val SORT = 22
    const val SELECT = 23
    const val SIDEBAR = 24
    const val CLOSE = 25
    const val LENS = 26
    const val PLAY = 27
    const val SHARE = 28
    const val TRASH = 29
    const val BATTERY = 30
    const val UNLOCK = 31
    const val LENS_FRONT = 32
    const val IMPORT = 33
    const val SLATE_CLIP = 34
    const val LUT = 35
    const val STILL = 36
    // the Photo mode's tools (#273)
    const val DRIVE = 37
    const val FORMAT = 38
    const val TIMER = 39
    // 0.5.1: the camera screen's round buttons and the level's quick toggle
    const val ROTATE = 40
    const val EYE = 41
    const val EYE_OFF = 42
    const val PAUSE = 43
    const val RESUME = 44
    const val LEVEL = 45
    const val TORCH = 46

    private val P = Path()
    private val R = RectF()

    /** Draw icon [id] centred at ([cx], [cy]) in a square of [size] px; turned in place with the
     *  phone ([turn], GlyphTurn, #413) unless it is part of something turned as a whole. */
    fun draw(c: Canvas, id: Int, cx: Float, cy: Float, size: Float, stroke: Paint, turn: Boolean = true) {
        val s = size / 24f
        c.save()
        val g = GlyphTurn.deg
        if (turn && g != 0f) c.rotate(g, cx, cy)
        c.translate(cx - size / 2f, cy - size / 2f)
        c.scale(s, s)
        val w = stroke.strokeWidth
        stroke.strokeWidth = w / s
        val st = stroke.style
        stroke.style = Paint.Style.STROKE
        when (id) {
            SLATE -> {
                rr(c, 3f, 9f, 21f, 20f, 1.5f, stroke)
                path(c, stroke) {
                    moveTo(3f, 9f); lineTo(4f, 4.5f); lineTo(20f, 4.5f); lineTo(21f, 9f)
                    moveTo(8f, 4.5f); lineTo(6.5f, 9f); moveTo(13f, 4.5f); lineTo(11.5f, 9f)
                    moveTo(18f, 4.5f); lineTo(16.5f, 9f)
                    moveTo(7f, 13.5f); lineTo(17f, 13.5f); moveTo(7f, 16.5f); lineTo(13f, 16.5f)
                }
            }
            SLATE_CLIP -> {
                rr(c, 4f, 6f, 20f, 19f, 1.5f, stroke)
                c.drawLine(8f, 10f, 16f, 10f, stroke)
                c.drawLine(8f, 13f, 16f, 13f, stroke)
                c.drawLine(8f, 16f, 12f, 16f, stroke)
            }
            ZOOM -> {
                c.drawCircle(10f, 10f, 6f, stroke)
                c.drawLine(14.5f, 14.5f, 20f, 20f, stroke)
                c.drawLine(7.5f, 10f, 12.5f, 10f, stroke)
                c.drawLine(10f, 7.5f, 10f, 12.5f, stroke)
            }
            STAB -> {
                rr(c, 6f, 7f, 18f, 17f, 2f, stroke)
                c.drawCircle(12f, 12f, 2.5f, stroke)
                path(c, stroke) { moveTo(2.5f, 9f); lineTo(2.5f, 15f); moveTo(21.5f, 9f); lineTo(21.5f, 15f) }
            }
            EXPOSURE -> {
                c.drawCircle(12f, 12f, 8.5f, stroke)
                c.drawLine(6f, 18f, 18f, 6f, stroke)
                c.drawLine(7f, 9f, 11f, 9f, stroke)
                c.drawLine(9f, 7f, 9f, 11f, stroke)
                c.drawLine(13f, 15.5f, 17f, 15.5f, stroke)
            }
            FOCUS -> {
                corners(c, 4f, 6f, 20f, 18f, 3.5f, stroke)
                c.drawCircle(12f, 12f, 2.5f, stroke)
            }
            TOOLS -> corners(c, 3.5f, 5f, 20.5f, 19f, 4f, stroke)
            DRIVE -> {
                // three stacked frames: one press, several pictures
                rr(c, 3f, 9f, 15f, 19f, 1.5f, stroke)
                path(c, stroke) { moveTo(6f, 9f); lineTo(6f, 6.5f); lineTo(18f, 6.5f); lineTo(18f, 16f); lineTo(15f, 16f) }
                path(c, stroke) { moveTo(9f, 6.5f); lineTo(9f, 4f); lineTo(21f, 4f); lineTo(21f, 13.5f); lineTo(18f, 13.5f) }
            }
            FORMAT -> {
                // a frame with RAW's corner cut and a shape marker
                path(c, stroke) { moveTo(3f, 6f); lineTo(16f, 6f); lineTo(21f, 11f); lineTo(21f, 18f); lineTo(3f, 18f); close() }
                path(c, stroke) { moveTo(16f, 6f); lineTo(16f, 11f); lineTo(21f, 11f) }
                c.drawLine(6.5f, 14.5f, 12.5f, 14.5f, stroke)
            }
            ROTATE -> {
                // a phone outline with a turning arrow
                rr(c, 8f, 3.5f, 16f, 15.5f, 1.5f, stroke)
                path(c, stroke) { moveTo(4f, 13f); cubicTo(4f, 18.5f, 9f, 21f, 15f, 20.5f) }
                path(c, stroke) { moveTo(13f, 18.5f); lineTo(15.2f, 20.5f); lineTo(13f, 22.5f) }
            }
            EYE, EYE_OFF -> {
                path(c, stroke) { moveTo(2.5f, 12f); cubicTo(6f, 5.5f, 18f, 5.5f, 21.5f, 12f); cubicTo(18f, 18.5f, 6f, 18.5f, 2.5f, 12f) }
                c.drawCircle(12f, 12f, 3f, stroke)
                if (id == EYE_OFF) c.drawLine(4f, 20f, 20f, 4f, stroke)
            }
            PAUSE -> {
                c.drawLine(9f, 6f, 9f, 18f, stroke)
                c.drawLine(15f, 6f, 15f, 18f, stroke)
            }
            RESUME -> path(c, stroke) { moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close() }
            TORCH -> {
                // a hand torch: the head, the body and its light (1.4.3, #556)
                P.reset()
                P.moveTo(7f, 5f)
                P.lineTo(17f, 5f)
                P.lineTo(15f, 10f)
                P.lineTo(9f, 10f)
                P.close()
                c.drawPath(P, stroke)
                c.drawLine(9.5f, 10f, 9.5f, 20f, stroke)
                c.drawLine(14.5f, 10f, 14.5f, 20f, stroke)
                c.drawLine(9.5f, 20f, 14.5f, 20f, stroke)
                c.drawLine(12f, 13f, 12f, 15.5f, stroke)
            }
            LEVEL -> {
                c.drawLine(3f, 12f, 9f, 12f, stroke)
                c.drawLine(15f, 12f, 21f, 12f, stroke)
                c.drawCircle(12f, 12f, 3f, stroke)
                c.drawLine(12f, 4f, 12f, 7f, stroke)
            }
            TIMER -> {
                c.drawCircle(12f, 13.5f, 7.5f, stroke)
                c.drawLine(12f, 13.5f, 12f, 9f, stroke)
                c.drawLine(12f, 13.5f, 15f, 15f, stroke)
                c.drawLine(10f, 3.5f, 14f, 3.5f, stroke)
                c.drawLine(12f, 3.5f, 12f, 6f, stroke)
            }
            FALSE_COLOR -> {
                rr(c, 3f, 5f, 21f, 19f, 2f, stroke)
                path(c, stroke) { moveTo(3f, 14f); cubicTo(7f, 8f, 10f, 18f, 14f, 11f); cubicTo(16f, 8f, 18f, 10f, 21f, 9f) }
            }
            SAFE -> {
                rr(c, 3f, 5f, 21f, 19f, 1.5f, stroke)
                rr(c, 6.5f, 8.5f, 17.5f, 15.5f, 0.5f, stroke)
            }
            GUIDES -> {
                rr(c, 3f, 5f, 21f, 19f, 1.5f, stroke)
                c.drawLine(3f, 9f, 21f, 9f, stroke)
                c.drawLine(3f, 15f, 21f, 15f, stroke)
            }
            GRID -> {
                rr(c, 3f, 5f, 21f, 19f, 1.5f, stroke)
                c.drawLine(9f, 5f, 9f, 19f, stroke)
                c.drawLine(15f, 5f, 15f, 19f, stroke)
                c.drawLine(3f, 9.7f, 21f, 9.7f, stroke)
                c.drawLine(3f, 14.3f, 21f, 14.3f, stroke)
            }
            PEAK -> {
                path(c, stroke) { moveTo(3f, 19f); lineTo(8f, 11f); lineTo(11f, 15f); lineTo(16f, 6f); lineTo(21f, 19f) }
                c.drawLine(14f, 4f, 18f, 4f, stroke)
            }
            ZEBRA -> {
                c.drawCircle(12f, 12f, 8.5f, stroke)
                c.save()
                P.reset()
                P.addCircle(12f, 12f, 8.5f, Path.Direction.CW)
                c.clipPath(P)
                for (i in -2..3)
                    c.drawLine(3f + i * 5, 21f, 13f + i * 5, 3f, stroke)
                c.restore()
            }
            LOCK, UNLOCK -> {
                rr(c, 5.5f, 11f, 18.5f, 20f, 1.5f, stroke)
                path(c, stroke) {
                    moveTo(8.5f, 11f); lineTo(8.5f, 8f)
                    if (id == LOCK) {
                        cubicTo(8.5f, 3.5f, 15.5f, 3.5f, 15.5f, 8f); lineTo(15.5f, 11f)
                    } else {
                        cubicTo(8.5f, 3.5f, 15.5f, 3.5f, 15.5f, 7f)
                    }
                }
                c.drawLine(12f, 14.5f, 12f, 16.5f, stroke)
            }
            LUT -> {
                // a cube seen corner-on: the 3D table
                path(c, stroke) {
                    moveTo(12f, 3f); lineTo(20f, 7.5f); lineTo(20f, 16.5f); lineTo(12f, 21f); lineTo(4f, 16.5f); lineTo(4f, 7.5f); close()
                    moveTo(4f, 7.5f); lineTo(12f, 12f); lineTo(20f, 7.5f); moveTo(12f, 12f); lineTo(12f, 21f)
                }
            }
            STILL -> {
                // a still frame: a camera body with a round lens
                rr(c, 3f, 7f, 21f, 19f, 2f, stroke)
                path(c, stroke) { moveTo(8f, 7f); lineTo(9.5f, 4.5f); lineTo(14.5f, 4.5f); lineTo(16f, 7f) }
                c.drawCircle(12f, 13f, 3.5f, stroke)
            }
            CAMERA -> {
                rr(c, 2.5f, 7f, 16f, 18f, 2f, stroke)
                path(c, stroke) { moveTo(16f, 10.5f); lineTo(21.5f, 7.5f); lineTo(21.5f, 17.5f); lineTo(16f, 14.5f) }
                c.drawCircle(6.5f, 4.5f, 2f, stroke)
                c.drawCircle(12f, 4.5f, 2f, stroke)
            }
            MEDIA -> {
                rr(c, 3f, 5f, 21f, 19f, 1.5f, stroke)
                path(c, stroke) { moveTo(10f, 9f); lineTo(15f, 12f); lineTo(10f, 15f); close() }
                c.drawLine(6f, 5f, 6f, 19f, stroke)
                c.drawLine(18f, 5f, 18f, 19f, stroke)
            }
            SETTINGS -> {
                c.drawCircle(12f, 12f, 3f, stroke)
                for (i in 0 until 6) {
                    val a = PI / 3 * i
                    val x = cos(a).toFloat()
                    val y = sin(a).toFloat()
                    c.drawLine(12 + x * 6, 12 + y * 6, 12 + x * 9, 12 + y * 9, stroke)
                }
                c.drawCircle(12f, 12f, 6f, stroke)
            }
            BACK, LEFT -> path(c, stroke) { moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f) }
            RIGHT -> path(c, stroke) { moveTo(9f, 5f); lineTo(16f, 12f); lineTo(9f, 19f) }
            CHECK -> path(c, stroke) { moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19.5f, 7f) }
            STORAGE -> {
                path(c, stroke) { moveTo(6f, 3f); lineTo(15f, 3f); lineTo(19f, 7f); lineTo(19f, 21f); lineTo(6f, 21f); close() }
                c.drawLine(9f, 6f, 9f, 9f, stroke)
                c.drawLine(12f, 6f, 12f, 9f, stroke)
                c.drawLine(15f, 7f, 15f, 9f, stroke)
            }
            SORT -> {
                c.drawLine(4f, 7f, 13f, 7f, stroke)
                c.drawLine(4f, 12f, 11f, 12f, stroke)
                c.drawLine(4f, 17f, 9f, 17f, stroke)
                c.drawLine(17.5f, 5f, 17.5f, 19f, stroke)
                path(c, stroke) { moveTo(14.5f, 16f); lineTo(17.5f, 19f); lineTo(20.5f, 16f) }
            }
            SELECT -> {
                rr(c, 3f, 7f, 16f, 19f, 1.5f, stroke)
                path(c, stroke) { moveTo(7f, 4f); lineTo(19f, 4f); lineTo(19f, 15f) }
                path(c, stroke) { moveTo(6f, 13f); lineTo(9f, 16f); lineTo(13.5f, 10.5f) }
            }
            SIDEBAR -> {
                rr(c, 3f, 5f, 21f, 19f, 2f, stroke)
                c.drawLine(9f, 5f, 9f, 19f, stroke)
            }
            CLOSE -> {
                c.drawLine(6f, 6f, 18f, 18f, stroke)
                c.drawLine(18f, 6f, 6f, 18f, stroke)
            }
            LENS, LENS_FRONT -> {
                c.drawCircle(12f, 12f, 8.5f, stroke)
                c.drawCircle(12f, 12f, 4.5f, stroke)
                if (id == LENS_FRONT) c.drawLine(12f, 1.5f, 12f, 3.5f, stroke) else c.drawCircle(15f, 9f, 0.8f, stroke)
            }
            PLAY -> path(c, stroke) { moveTo(8f, 5f); lineTo(19f, 12f); lineTo(8f, 19f); close() }
            SHARE -> {
                c.drawCircle(6f, 12f, 2.5f, stroke)
                c.drawCircle(18f, 6f, 2.5f, stroke)
                c.drawCircle(18f, 18f, 2.5f, stroke)
                c.drawLine(8.2f, 10.8f, 15.8f, 7.2f, stroke)
                c.drawLine(8.2f, 13.2f, 15.8f, 16.8f, stroke)
            }
            TRASH -> {
                c.drawLine(4f, 6.5f, 20f, 6.5f, stroke)
                path(c, stroke) {
                    moveTo(6f, 6.5f); lineTo(7f, 20f); lineTo(17f, 20f); lineTo(18f, 6.5f)
                    moveTo(9.5f, 6.5f); lineTo(10f, 3.5f); lineTo(14f, 3.5f); lineTo(14.5f, 6.5f)
                }
            }
            BATTERY -> {
                rr(c, 2.5f, 7f, 19.5f, 17f, 1.5f, stroke)
                c.drawLine(21.5f, 10.5f, 21.5f, 13.5f, stroke)
            }
            IMPORT -> path(c, stroke) {
                moveTo(4f, 14f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 14f)
                moveTo(12f, 3f); lineTo(12f, 15f); moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
            }
        }
        stroke.style = st
        stroke.strokeWidth = w
        c.restore()
    }

    private inline fun path(c: Canvas, p: Paint, build: Path.() -> Unit) {
        P.reset()
        P.build()
        c.drawPath(P, p)
    }

    private fun rr(c: Canvas, l: Float, t: Float, r: Float, b: Float, rad: Float, p: Paint) {
        R.set(l, t, r, b)
        c.drawRoundRect(R, rad, rad, p)
    }

    private fun corners(c: Canvas, l: Float, t: Float, r: Float, b: Float, len: Float, p: Paint) = path(c, p) {
        moveTo(l, t + len); lineTo(l, t); lineTo(l + len, t)
        moveTo(r - len, t); lineTo(r, t); lineTo(r, t + len)
        moveTo(r, b - len); lineTo(r, b); lineTo(r - len, b)
        moveTo(l + len, b); lineTo(l, b); lineTo(l, b - len)
    }
}
