package app.reelmark.camera

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.roundToInt

/** Reelmark's look: warm graphite surfaces, an amber accent, white text, red only for recording.
 *  Every size is in dp (scaled by the screen density), so the same layout fits a 4K 640 dpi phone
 *  and an ordinary 420 dpi phone.
 */
object Theme {
    const val BG = 0xFF141312.toInt()          // window
    const val PANEL = 0xFF1E1C1A.toInt()       // cards, bars
    const val PANEL_HI = 0xFF2A2724.toInt()    // pressed / raised
    const val LINE = 0xFF3A3632.toInt()        // dividers, ticks
    const val TEXT = 0xFFF4F1EC.toInt()
    const val TEXT_DIM = 0xFF9C958C.toInt()
    const val TEXT_OFF = 0xFF5C5650.toInt()    // unavailable controls
    const val ACCENT = 0xFFFFB43A.toInt()      // amber: selection, auto badges
    const val ACCENT_INK = 0xFF1B1408.toInt()  // text on amber
    const val REC = 0xFFE8452C.toInt()         // recording red
    const val OK = 0xFF59C36A.toInt()
    const val WARN = 0xFFF2C94C.toInt()
    const val SCRIM = 0xB0141312.toInt()       // translucent panels over the preview

    val BOLD: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    val REG: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    val MONO: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)

    private var density = 1f

    fun init(c: Context) {
        density = c.resources.displayMetrics.density
    }

    fun dp(v: Float): Float = v * density

    fun dpi(v: Float): Int = (v * density).roundToInt()

    fun text(sizeDp: Float, color: Int, tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = dp(sizeDp)
        this.color = color
        typeface = tf
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    fun stroke(color: Int, widthDp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(widthDp)
        this.color = color
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
}
