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

    /** The overlay panels' colour (Reelmark's graphite) at [pct] percent opacity, 20-100. */
    fun scrim(pct: Int): Int = ((pct.coerceIn(20, 100) * 255 / 100) shl 24) or 0x141312

    /** Every size's factor for the style (1.1.0, #300): modern 1, retro compact. */
    fun styleScale(retro: Boolean): Float = if (retro) 0.88f else 1f
}
