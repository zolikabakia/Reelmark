package app.reelmark.camera

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import kotlin.math.roundToInt

/** Reelmark's look: warm graphite surfaces, an amber accent, white text, red only for recording.
 *  Every size is in dp (scaled by the screen density), so the same layout fits a 4K 640 dpi phone
 *  and an ordinary 420 dpi phone.
 */
/** Shows the dialog in the theme's colours (1.4.0, #533). */
fun android.app.AlertDialog.Builder.showThemed(): android.app.AlertDialog = show().also { Theme.styleDialog(it) }

object Theme {
    // the theme's surfaces and text (1.4.0, #533: Settings > Theme; Reelmark's graphite by default), set before any
    // view is made
    var BG = 0xFF141312.toInt()          // window
        private set
    var PANEL = 0xFF1E1C1A.toInt()       // cards, bars
        private set
    var PANEL_HI = 0xFF2A2724.toInt()    // pressed / raised
        private set
    var LINE = 0xFF3A3632.toInt()        // dividers, ticks
        private set
    var TEXT = 0xFFF4F1EC.toInt()
        private set
    var TEXT_DIM = 0xFF9C958C.toInt()
        private set
    var TEXT_OFF = 0xFF5C5650.toInt()    // unavailable controls
        private set
    /** Strokes this much heavier (the high-contrast theme's 1.5). */
    var strokeScale = 1f
        private set
    /** The theme in use. */
    var palette: Look.Palette = Look.PALETTES[0]
        private set
    /** Panels over the picture's edges (1.4.0): the theme's window colour, translucent. */
    val EDGE_SCRIM get() = (0xC0 shl 24) or (BG and 0xFFFFFF)
    /** The accent (selection, auto badges, the level when level): amber unless chosen in
     *  Settings > Accent colour (0.4.0); set before the screen is built. */
    var ACCENT = 0xFFFFB43A.toInt()
        private set
    /** Text on the accent: dark on a light accent, white on a dark one. */
    var ACCENT_INK = 0xFF1B1408.toInt()
        private set
    const val REC = 0xFFE8452C.toInt()         // recording red
    const val OK = 0xFF59C36A.toInt()
    const val WARN = 0xFFF2C94C.toInt()
    /** Translucent panels over the preview; their opacity is Settings > Overlay opacity. */
    var SCRIM = 0xB0141312.toInt()
        private set

    /** The accents offered, by key: Reelmark's amber first, then 0.5.0's swatches (the colours
     *  of the person's other camera app), and "system" for the phone's own accent colour. */
    val ACCENTS = linkedMapOf(
            "amber" to ("Amber" to 0xFFFFB43A.toInt()),
            "coral" to ("Coral" to 0xFFFF7A59.toInt()),
            "lime" to ("Lime" to 0xFFB6E04A.toInt()),
            "cyan" to ("Cyan" to 0xFF4FD3E8.toInt()),
            "blue" to ("Blue" to 0xFF5B8CFF.toInt()),
            "violet" to ("Violet" to 0xFFB58CFF.toInt()),
            "white" to ("White" to 0xFFF4F1EC.toInt()),
            "green" to ("Green" to 0xFF1DB954.toInt()),
            "mint" to ("Mint" to 0xFF3BE877.toInt()),
            "sky" to ("Sky" to 0xFF7FD8EA.toInt()),
            "azure" to ("Azure" to 0xFF45A8F0.toInt()),
            "royal" to ("Royal blue" to 0xFF3A86FF.toInt()),
            "lilac" to ("Lilac" to 0xFFE89BF7.toInt()),
            "blush" to ("Blush" to 0xFFEFD0F5.toInt()),
            "red" to ("Red" to 0xFFFF5964.toInt()),
            "vermilion" to ("Vermilion" to 0xFFFF3B1F.toInt()),
            "yellow" to ("Yellow" to 0xFFFFEE58.toInt()),
            "orange" to ("Orange" to 0xFFFFA62B.toInt()),
            "gold" to ("Gold" to 0xFFEFCB4C.toInt()),
            "sand" to ("Sand" to 0xFFFFD580.toInt()),
            "peach" to ("Peach" to 0xFFF4C7A1.toInt()),
            "rose" to ("Rose" to 0xFFEBA9AA.toInt()),
            "silver" to ("Silver" to 0xFFBDBDBD.toInt()),
            "system" to ("The phone's own colour" to 0xFFFFB43A.toInt()))

    /** The phone's own accent (Android 12+ wallpaper colours), set by [init]; amber before. */
    private var systemAccent = 0xFFFFB43A.toInt()

    /** Applies the chosen accent, overlay opacity (percent) and style ([retro], 1.1.0, #300); before
     *  any view is made. */
    fun applyLook(accentKey: String, opacityPct: Int, retro: Boolean = false, themeKey: String = "graphite") {
        val p = Look.palette(themeKey)
        palette = p
        BG = p.bg
        PANEL = p.panel
        PANEL_HI = p.panelHi
        LINE = p.line
        TEXT = p.text
        TEXT_DIM = p.textDim
        TEXT_OFF = p.textOff
        strokeScale = p.strokeScale
        val chosen = if (accentKey == "system") systemAccent else ACCENTS[accentKey]?.second ?: ACCENTS.getValue("amber").second
        ACCENT = Look.accentFor(p, chosen, accentKey == "amber")
        ACCENT_INK = inkOn(ACCENT)
        SCRIM = Look.scrim(opacityPct, p.bg)
        // retro: the same controls, compact, in monospaced lettering like an old camera's display
        BOLD = if (retro) MONO else MODERN_BOLD
        REG = if (retro) MONO_REG else MODERN_REG
        scale = Look.styleScale(retro)
    }

    fun inkOn(c: Int) = Look.inkOn(c)

    fun scrim(pct: Int) = Look.scrim(pct)

    private val MODERN_BOLD: Typeface = Typeface.create("sans-serif-condensed", Typeface.BOLD)
    private val MODERN_REG: Typeface = Typeface.create("sans-serif-condensed", Typeface.NORMAL)
    val MONO: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    private val MONO_REG: Typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    /** The lettering: condensed sans (modern) or monospace (retro, #300). */
    var BOLD: Typeface = MODERN_BOLD
        private set
    var REG: Typeface = MODERN_REG
        private set
    /** Every size times this: 1 (modern) or smaller (retro, #300). */
    private var scale = 1f

    /** The retro style is applied now (#300). */
    val retro get() = scale < 1f

    private var density = 1f

    fun init(c: Context) {
        density = c.resources.displayMetrics.density
        // the phone's own accent: a light tone of its wallpaper colours (Android 12+)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S)
            systemAccent = try {
                c.getColor(android.R.color.system_accent1_200)
            } catch (_: Exception) {
                systemAccent
            }
    }

    fun dp(v: Float): Float = v * density * scale

    fun dpi(v: Float): Int = (v * density * scale).roundToInt()

    fun text(sizeDp: Float, color: Int, tf: Typeface) = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
        textSize = dp(sizeDp)
        this.color = color
        typeface = tf
    }

    fun fill(color: Int) = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

    /** The darkest surface (the tab strip, the bands outside the safe area): the window colour a little darker. */
    val DEEP: Int get() = Look.darker(BG)

    /** A dialog in the theme's colours (1.4.0, #533): its panel, text and accent buttons. */
    fun styleDialog(d: android.app.AlertDialog) {
        d.window?.setBackgroundDrawable(android.graphics.drawable.GradientDrawable().apply {
            setColor(PANEL)
            cornerRadius = dp(16f)
            setStroke(maxOf(1, (dp(1f) * strokeScale).roundToInt()), LINE)
        })
        for (b in intArrayOf(android.content.DialogInterface.BUTTON_POSITIVE, android.content.DialogInterface.BUTTON_NEGATIVE,
                android.content.DialogInterface.BUTTON_NEUTRAL))
            d.getButton(b)?.setTextColor(ACCENT)
        d.findViewById<android.widget.TextView>(android.R.id.message)?.setTextColor(TEXT)
        d.listView?.setBackgroundColor(PANEL)
    }

    fun stroke(color: Int, widthDp: Float) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(widthDp) * strokeScale   // heavier in the high-contrast theme (1.4.0, #533)
        this.color = color
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
}
