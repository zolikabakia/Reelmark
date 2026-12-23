package app.reelmark.camera.ui

import android.content.Context
import android.widget.FrameLayout
import kotlin.math.roundToInt

/** Holds the engine's camera view and overlay. The engine sizes its view to the camera's aspect
 *  ratio; here that view is made to cover the whole box (centred, edges cropped) instead of
 *  sitting small in a corner, so the picture fills the 16:9 frame in portrait and landscape.
 */
class PreviewHost(c: Context) : FrameLayout(c) {
    init {
        clipChildren = true
    }

    override fun onMeasure(wSpec: Int, hSpec: Int) {
        val w = MeasureSpec.getSize(wSpec)
        val h = MeasureSpec.getSize(hSpec)
        setMeasuredDimension(w, h)
        // first ask each child for its aspect-correct size inside a generous box ...
        val big = maxOf(w, h) * 4
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            c.measure(MeasureSpec.makeMeasureSpec(big, MeasureSpec.AT_MOST), MeasureSpec.makeMeasureSpec(big, MeasureSpec.AT_MOST))
            val cw = c.measuredWidth
            val ch = c.measuredHeight
            if (cw <= 0 || ch <= 0) {
                c.measure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY))
                continue
            }
            // ... then scale that shape up until it covers the box
            val s = maxOf(w / cw.toFloat(), h / ch.toFloat())
            c.measure(MeasureSpec.makeMeasureSpec((cw * s).roundToInt(), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec((ch * s).roundToInt(), MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        for (i in 0 until childCount) {
            val c = getChildAt(i)
            val x = (r - l - c.measuredWidth) / 2
            val y = (b - t - c.measuredHeight) / 2
            c.layout(x, y, x + c.measuredWidth, y + c.measuredHeight)
        }
    }
}
