package app.reelmark.camera.colour

/** What the colour pipeline does for one clip, worked out from the person's choice and what the
 *  camera can give (pure; unit-tested).
 *
 *  - [Mode.NONE]: nothing changes; the camera's own picture is recorded and shown.
 *  - [Mode.LOOK]: the picture is turned into RM Log and the LUT is applied to both the clip and
 *    the screen ("look recorded").
 *  - [Mode.LOG]: the clip is RM Log, the screen shows the LUT ("log recorded, look on screen").
 *
 *  RM Log comes from the camera itself where it takes a contrast curve ([Source.CURVE]: the curve
 *  is RM Log, the GPU does nothing to it); otherwise the GPU converts the camera's standard
 *  picture ([Source.STANDARD], taken as sRGB) or its HLG output ([Source.HLG]) to RM Log. */
data class ColourPlan(val mode: Mode, val lutId: String?, val interp: Lut.Interp, val measureLook: Boolean, val source: Source,
                      /** "Look in proxy": with the log in the clip, the proxy carries the look (#212). */
                      val lookInProxy: Boolean = true,
                      /** RM Log's strength (1.1.0, #301): Log low, Log, Log strong. */
                      val strength: LogStrength = LogStrength.NORMAL) {
    enum class Mode(val key: String) {
        NONE("none"), LOOK("look"), LOG("log");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: NONE
        }
    }

    enum class Source { CURVE, STANDARD, HLG }

    /** The GPU's first step: none, sRGB or HLG to RM Log, or (1.1.8, #471) HLG to Rec.709 SDR for
     *  what an HLG take derives (its proxy, its stills), which are tagged SDR. */
    enum class Convert { NONE, FROM_SRGB, FROM_HLG, HLG_TO_709 }

    val active get() = mode != Mode.NONE

    /** The camera is asked for the RM Log curve. */
    val cameraCurve get() = active && source == Source.CURVE

    /** The GPU's first step, before any LUT. */
    val convert: Convert
        get() = when {
            !active -> Convert.NONE
            source == Source.STANDARD -> Convert.FROM_SRGB
            source == Source.HLG -> Convert.FROM_HLG
            else -> Convert.NONE
        }

    /** The screen shows the LUT (needs a LUT that loaded). */
    val previewLut get() = active && lutId != null

    /** The clip carries the LUT. */
    val recordLut get() = mode == Mode.LOOK && lutId != null

    /** The proxy carries the LUT (#212): always with the look in the clip (the proxy is the same
     *  picture), and with the log in the clip when "Look in proxy" is on, as cinema cameras do: the
     *  clip keeps RM Log for grading while editors and clients see the look. */
    val proxyLut get() = recordLut || (mode == Mode.LOG && lutId != null && lookInProxy)

    /** The take needs the LUT on the GPU from its first frame: for the clip, or for a proxy
     *  ([proxy]: one is recorded) that carries it (#160, #212). */
    fun lutAtPress(proxy: Boolean) = recordLut || (proxy && proxyLut)

    /** The take's colour note, the proxy included (#212): "Clip: RM Log; proxy: look RM Rich" when
     *  only the proxy carries the look; otherwise as [describe]. */
    fun describe(lutTitle: String?, proxy: Boolean): String =
            if (proxy && mode == Mode.LOG && proxyLut && lutTitle != null) "Clip: RM Log; proxy: look $lutTitle"
            else describe(lutTitle)

    /** What the analysis copy (histogram, zebra, peaking, false colour) needs done on the CPU:
     *  the same conversion, and the LUT too when the look is measured. */
    val analysisLut get() = previewLut && measureLook

    /** What the clip's notes say about its colour ("RM Log, look on screen: RM Rich"). */
    fun describe(lutTitle: String?): String = when {
        !active -> ""
        mode == Mode.LOOK && lutTitle != null -> "Look: $lutTitle"
        mode == Mode.LOOK -> logName
        lutTitle != null -> "$logName (on screen: $lutTitle)"
        else -> logName
    }

    /** The log's name in notes: "RM Log", "RM Log low", "RM Log strong" (#301). */
    val logName get() = when (strength) { LogStrength.LOW -> "RM Log low"; LogStrength.STRONG -> "RM Log strong"; else -> "RM Log" }

    companion object {
        /** The conversion as a 256-entry table (0..1) for the CPU (the analysis copy). */
        fun convertTable(c: Convert, s: LogStrength = LogStrength.NORMAL): FloatArray? = when (c) {
            Convert.NONE -> null
            Convert.FROM_SRGB -> FloatArray(256) { s.encode(Transfer.srgbToLinear(it / 255.0)).toFloat() }
            // HLG's peak is ~12x reference white; reference white (75 % HLG) maps to RM Log's clip
            Convert.FROM_HLG -> FloatArray(256) { s.encode(Transfer.hlgToLinear(it / 255.0) * HLG_SCALE).toFloat() }
            // grey only (the table is per channel): the gamut step needs all three (#471)
            Convert.HLG_TO_709 -> FloatArray(256) { Transfer.rec709((Transfer.hlgToLinear(it / 255.0) * HLG_SCALE).coerceIn(0.0, 1.0)).toFloat() }
        }

        /** The table the analysis copy goes through before a LUT (#301): the conversion, then a log
         *  of another strength as RM Log's own code, which the looks are made for; null when nothing
         *  is to be done. */
        fun lutInputTable(c: Convert, s: LogStrength): FloatArray? {
            val t = convertTable(c, s)
            if (s == LogStrength.NORMAL) return t
            return FloatArray(256) { i -> s.toRmLog((t?.get(i) ?: (i / 255f)).toDouble()).toFloat() }
        }

        /** HLG scene light 1.0 is its peak; 0.75 HLG code (reference white) is ~0.265 of that. */
        const val HLG_SCALE = 1 / 0.2646
    }
}
