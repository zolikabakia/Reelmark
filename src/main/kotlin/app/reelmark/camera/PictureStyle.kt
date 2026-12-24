package app.reelmark.camera

/** Picture styles (the person's request, 0.4.0): ready-made colour settings, each a colour mode, a
 *  look and the camera's own curve, applied together; afterwards every part can still be changed
 *  on its own (the LUT tool, Settings > Colour). All of Reelmark's own making. Pure; unit-tested. */
object PictureStyle {
    class Style(val key: String, val title: String, val colourMode: String, val lut: String, val color: String, val codec: String? = null)

    val ALL = listOf(
            Style("standard", "Standard", "none", "b:rm709", "rec709"),
            Style("neutral", "Neutral", "look", "b:rmsoft", "rec709"),
            Style("vivid", "Vivid", "look", "b:rmvivid", "rec709"),
            Style("portrait", "Portrait", "look", "b:rmportrait", "rec709"),
            Style("landscape", "Landscape", "look", "b:rmlandscape", "rec709"),
            Style("mono", "Monochrome", "look", "b:rmmono", "rec709"),
            Style("flat", "Flat (the camera's own flat curve)", "none", "b:rm709", "flat"),
            Style("rmlog", "RM Log", "log", "b:rm709", "rec709"),
            Style("rmlogfilm", "RM Log, RM Film on screen", "log", "b:rmfilm", "rec709"),
            // HLG records the camera's own HDR picture: no look (#164); offered where it can record
            Style("hlg", "HLG (HDR, where the phone records it)", "none", "b:rm709", "rec709", codec = "hlg"),
    )

    fun of(key: String?) = ALL.firstOrNull { it.key == key }

    /** The settings a style sets, by Prefs key. */
    fun settings(s: Style): Map<String, String> = buildMap {
        put(Prefs.COLOUR_MODE, s.colourMode)
        put(Prefs.LUT, s.lut)
        put(Prefs.COLOR, s.color)
        // a log style is RM Log itself, not a strength left from a profile (#386)
        if (s.colourMode == "log") put(Prefs.LOG_STRENGTH, "normal")
        s.codec?.let { put(Prefs.CODEC, it) }
    }
}
