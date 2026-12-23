package app.reelmark.camera

import org.json.JSONObject

/** Presets that come with Reelmark (the person's request, 0.4.0), added to the person's own
 *  presets once; they load like them and can be deleted, and Settings > Restore the shipped
 *  presets brings back the ones deleted. Each holds only the settings it is about. Photo presets
 *  (night, RAW landscape, portrait) come with the photo mode (#273). */
object ShippedPresets {
    /** Name -> settings (Prefs key -> value; ints and booleans as their own types). */
    val ALL: Map<String, Map<String, Any>> = linkedMapOf(
            "Cinema 24p log" to mapOf(Prefs.FPS to 24, Prefs.CODEC to "hevc10", Prefs.COLOUR_MODE to "log", Prefs.LUT to "b:rm709",
                    Prefs.SHUTTER_ANGLE to true, Prefs.PROXY to true, Prefs.LOOK_IN_PROXY to true, Prefs.CLIP_SHAPE to "landscape"),
            "Film look 24p" to mapOf(Prefs.FPS to 24, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "look", Prefs.LUT to "b:rmfilm",
                    Prefs.SHUTTER_ANGLE to true, Prefs.CLIP_SHAPE to "landscape"),
            "Vlog 30p" to mapOf(Prefs.FPS to 30, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "look", Prefs.LUT to "b:rmportrait",
                    Prefs.STAB to true, Prefs.CLIP_SHAPE to "auto"),
            "Sports 60p" to mapOf(Prefs.FPS to 60, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "none", Prefs.SHUTTER_AUTO to true,
                    Prefs.ISO_AUTO to true, Prefs.STAB to true, Prefs.CLIP_SHAPE to "landscape"),
    )

    /** A shipped preset as saved presets are kept. */
    fun json(name: String): JSONObject {
        val o = JSONObject()
        for ((k, v) in ALL.getValue(name)) o.put(k, v)
        return o
    }

    /** [all] (the presets saved) with the shipped ones it lacks added; [onlyNew]: only on the
     *  first start of 0.4.0, so a shipped preset deleted stays deleted until restored. */
    fun addMissing(all: JSONObject): Int {
        var n = 0
        for (name in ALL.keys) if (!all.has(name)) {
            all.put(name, json(name))
            n++
        }
        return n
    }
}
