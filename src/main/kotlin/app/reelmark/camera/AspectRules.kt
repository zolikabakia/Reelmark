package app.reelmark.camera

import java.util.Locale

/** Custom aspect ratios (1.3.1, #494): what the person types (2.39:1, 1.85, 65:24, 4:5, 16x9), read as the long
 *  side over the short one and kept within [MIN]..[MAX]; the video frame's shape from its choice. The ratio is the
 *  frame's own way round: a vertical clip or an upright photo takes it standing up. Pure; unit-tested. */
object AspectRules {
    const val MIN = 1.0
    const val MAX = 3.0

    /** [text] as a ratio, long side over short (4:5 reads as 1.25), or null when it can't be read or lies outside
     *  [MIN]..[MAX]. */
    fun parse(text: String?): Double? {
        val t = text?.trim()?.replace(',', '.')?.takeIf { it.isNotEmpty() } ?: return null
        val parts = t.split(':', 'x', 'X', '/', '\u00d7').map { it.trim() }
        val r = when (parts.size) {
            1 -> parts[0].toDoubleOrNull()
            2 -> {
                val a = parts[0].toDoubleOrNull()
                val b = parts[1].toDoubleOrNull()
                if (a == null || b == null || a <= 0 || b <= 0) null else a / b
            }
            else -> null
        } ?: return null
        if (r <= 0 || r.isNaN() || r.isInfinite()) return null
        val n = if (r >= 1) r else 1 / r
        return if (n in MIN..MAX) n else null
    }

    /** What the person is told when [text] isn't a ratio Reelmark takes. */
    const val HOW = "Enter a ratio from 1:1 to 3:1, such as 2.39:1, 1.85, 65:24 or 4:5"

    /** A ratio as shown: "2.39:1", "1.25:1". */
    fun label(r: Double): String = String.format(Locale.US, "%.2f:1", r).replace(".00:1", ":1")

    /** The video frame's choices: key, title. */
    val VIDEO_FRAMES = listOf("16:9" to "16:9 (standard)", "2.39" to "2.39:1 (scope)", "1.85" to "1.85:1 (flat)",
            "4:3" to "4:3", "1:1" to "1:1", "custom" to "Custom ratio")

    /** The video frame's shape, long side over short: the choice, or the custom ratio typed ([custom]; 16:9 when it
     *  can't be read). */
    fun videoRatio(choice: String, custom: String): Double = when (choice) {
        "2.39" -> 2.39
        "1.85" -> 1.85
        "4:3" -> 4.0 / 3
        "1:1" -> 1.0
        "custom" -> customRatio(custom)
        else -> 16.0 / 9
    }

    /** The custom ratio as stored, or the one fallback (16:9) the clip and the frame lines share when it can't be
     *  read (1.3.2, #511: the guide fell back to 2.39). */
    fun customRatio(text: String?): Double = parse(text) ?: 16.0 / 9

    /** The frame-line guide's ratio: a ratio's number, or "custom" for the custom ratio, the clip's fallback when it
     *  can't be read. Pure; unit-tested. */
    fun guideRatio(guide: String, custom: String): Float =
            (if (guide == "custom") customRatio(custom) else guide.toDoubleOrNull() ?: 2.39).toFloat()

    /** The shape a take really has: a slow-motion take comes straight from the camera, uncropped, so its frame is
     *  the camera's 16:9 whatever is chosen (1.3.2, #508). Pure; unit-tested. */
    fun takeRatio(ratio: Double, slowMotion: Boolean): Double = if (slowMotion) 16.0 / 9 else ratio

    /** Whether a frame of [ratio] needs the pipeline's crop (it isn't the camera's 16:9). */
    fun cropped(ratio: Double): Boolean = kotlin.math.abs(ratio - 16.0 / 9) > 0.01
}
