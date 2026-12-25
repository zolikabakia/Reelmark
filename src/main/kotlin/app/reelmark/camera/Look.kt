package app.reelmark.camera

/** The colour rules of the screen's look (B13), kept apart from Theme (which needs Android's
 *  typefaces) so they can be unit-tested. */
object Look {
    /** Text colour readable on [c]: dark on light colours, white on dark ones. */
    fun inkOn(c: Int): Int {
        val r = (c shr 16) and 0xFF
        val g = (c shr 8) and 0xFF
        val b = c and 0xFF
        return if (0.299 * r + 0.587 * g + 0.114 * b > 140) 0xFF1B1408.toInt() else 0xFFFFFFFF.toInt()
    }

    /** The overlay panels' colour (the theme's window colour [rgb], Reelmark's graphite by default) at [pct] percent
     *  opacity, 20-100. */
    fun scrim(pct: Int, rgb: Int = 0x141312): Int = ((pct.coerceIn(20, 100) * 255 / 100) shl 24) or (rgb and 0xFFFFFF)

    /** A UI theme (1.4.0, #533): the window, panels, raised panels, lines, text, dim text and unavailable text, its own
     *  accent (null: the accent chosen in Settings) and how much heavier its strokes are. */
    class Palette(val key: String, val title: String, val bg: Int, val panel: Int, val panelHi: Int, val line: Int,
                  val text: Int, val textDim: Int, val textOff: Int, val accent: Int?, val strokeScale: Float,
                  /** The accent always used, whatever is chosen (the high-contrast theme's one bright colour). */
                  val accentFixed: Boolean = false)

    /** The themes: Reelmark's amber on graphite first, then purple, pink and high contrast (pure black and white, one
     *  bright accent, heavier strokes; WCAG AA and more, unit-tested). */
    val PALETTES = listOf(
            Palette("graphite", "Graphite (amber)", 0xFF141312.toInt(), 0xFF1E1C1A.toInt(), 0xFF2A2724.toInt(), 0xFF3A3632.toInt(),
                    0xFFF4F1EC.toInt(), 0xFF9C958C.toInt(), 0xFF5C5650.toInt(), null, 1f),
            Palette("purple", "Purple", 0xFF15121C.toInt(), 0xFF201A2B.toInt(), 0xFF2D2540.toInt(), 0xFF433857.toInt(),
                    0xFFF3EFFA.toInt(), 0xFFAA9EBE.toInt(), 0xFF5E5470.toInt(), 0xFFB58CFF.toInt(), 1f),
            Palette("pink", "Pink", 0xFF1B1216.toInt(), 0xFF291B22.toInt(), 0xFF3A2530.toInt(), 0xFF573846.toInt(),
                    0xFFFAEFF4.toInt(), 0xFFBEA0AE.toInt(), 0xFF70545F.toInt(), 0xFFFF7EB6.toInt(), 1f),
            Palette("contrast", "High contrast (black and white)", 0xFF000000.toInt(), 0xFF000000.toInt(), 0xFF262626.toInt(), 0xFFFFFFFF.toInt(),
                    0xFFFFFFFF.toInt(), 0xFFE6E6E6.toInt(), 0xFFA0A0A0.toInt(), 0xFFFFE500.toInt(), 1.5f, accentFixed = true))

    fun palette(key: String): Palette = PALETTES.firstOrNull { it.key == key } ?: PALETTES[0]

    /** The accent shown: the high-contrast theme's own always; another theme's own while the accent chosen is still
     *  the default amber; else the one chosen ([chosen], [chosenIsDefault]). */
    fun accentFor(p: Palette, chosen: Int, chosenIsDefault: Boolean): Int = when {
        p.accent != null && p.accentFixed -> p.accent
        p.accent != null && chosenIsDefault -> p.accent
        else -> chosen
    }

    /** [c] at 70 % of its brightness (opaque). */
    fun darker(c: Int): Int {
        fun ch(s: Int) = ((((c shr s) and 0xFF) * 0.7).toInt() and 0xFF) shl s
        return (0xFF shl 24) or ch(16) or ch(8) or ch(0)
    }

    /** WCAG relative luminance of [c] (sRGB). */
    fun luminance(c: Int): Double {
        fun ch(v: Int): Double {
            val s = v / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
    }

    /** WCAG contrast ratio of [a] and [b], 1..21. */
    fun contrast(a: Int, b: Int): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }

    /** Every size's factor for the style (1.1.0, #300): modern 1, retro compact. */
    fun styleScale(retro: Boolean): Float = if (retro) 0.88f else 1f
}
