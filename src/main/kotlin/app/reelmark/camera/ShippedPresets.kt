package app.reelmark.camera

import org.json.JSONObject

/** Presets that come with Reelmark (the person's request, 0.4.0; the photo ones with the Photo
 *  mode, 0.5.0, #273), added to the person's own presets once; they load like them and can be
 *  deleted, and Settings > Restore the shipped presets brings back the ones deleted. Each holds
 *  only the settings it is about, and the mode it is for. */
object ShippedPresets {
    /** Name -> settings (Prefs key -> value; ints and booleans as their own types). */
    val ALL: Map<String, Map<String, Any>> = linkedMapOf(
            "Cinema 24p log" to mapOf(Prefs.CAPTURE_MODE to "video", Prefs.FPS to 24, Prefs.CODEC to "hevc10", Prefs.COLOUR_MODE to "log", Prefs.LUT to "b:rm709",
                    Prefs.SHUTTER_ANGLE to true, Prefs.PROXY to true, Prefs.LOOK_IN_PROXY to true, Prefs.CLIP_SHAPE to "landscape"),
            "Film look 24p" to mapOf(Prefs.CAPTURE_MODE to "video", Prefs.FPS to 24, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "look", Prefs.LUT to "b:rmfilm",
                    Prefs.SHUTTER_ANGLE to true, Prefs.CLIP_SHAPE to "landscape"),
            "Vlog 30p" to mapOf(Prefs.CAPTURE_MODE to "video", Prefs.FPS to 30, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "look", Prefs.LUT to "b:rmportrait",
                    Prefs.STAB to true, Prefs.CLIP_SHAPE to "auto"),
            "Sports 60p" to mapOf(Prefs.CAPTURE_MODE to "video", Prefs.FPS to 60, Prefs.CODEC to "hevc", Prefs.COLOUR_MODE to "none", Prefs.SHUTTER_AUTO to true,
                    Prefs.ISO_AUTO to true, Prefs.STAB to true, Prefs.CLIP_SHAPE to "landscape"),
            // the Photo mode's (0.5.0)
            "Night photo" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "hdr", Prefs.HDR_N to 5, Prefs.PHOTO_TIMER to 2,
                    Prefs.PHOTO_FORMAT to "jpeg", Prefs.SHUTTER_AUTO to true, Prefs.ISO_AUTO to true),
            "Landscape RAW" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "single", Prefs.PHOTO_FORMAT to "raw_jpeg",
                    Prefs.PHOTO_ASPECT to "3:2", Prefs.PHOTO_TIMER to 2, Prefs.SHUTTER_AUTO to true, Prefs.ISO_AUTO to true),
            "Portrait" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "single", Prefs.PHOTO_FORMAT to "jpeg",
                    Prefs.PHOTO_ASPECT to "4:3", Prefs.PHOTO_TIMER to 0, Prefs.EV to 0),
            "Action burst" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "burst", Prefs.BURST_N to 10,
                    Prefs.PHOTO_FORMAT to "jpeg", Prefs.SHUTTER_AUTO to true, Prefs.ISO_AUTO to true),
            "Light trails" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "long", Prefs.LONG_KIND to "light", Prefs.LONG_S to 10,
                    Prefs.PHOTO_FORMAT to "jpeg"),
            "Smooth water" to mapOf(Prefs.CAPTURE_MODE to "photo", Prefs.PHOTO_DRIVE to "long", Prefs.LONG_KIND to "water", Prefs.LONG_S to 10,
                    Prefs.PHOTO_FORMAT to "jpeg"),
    )

    /** Which release first shipped each preset (1: 0.4.0's video presets, 2: 0.5.0's photo ones). */
    private fun since(name: String) = if (ALL[name]?.get(Prefs.CAPTURE_MODE) == "photo") 2 else 1

    /** The newest set of shipped presets (Prefs.SHIPPED_PRESETS counts the sets added). */
    const val LATEST = 2

    /** A shipped preset as saved presets are kept. */
    fun json(name: String): JSONObject {
        val o = JSONObject()
        for ((k, v) in ALL.getValue(name)) o.put(k, v)
        return o
    }

    /** [all] (the presets saved) with the shipped ones it lacks added: every one (Restore), or
     *  only those newer than set [after] (an upgrade adds the new ones; ones deleted stay deleted). */
    fun addMissing(all: JSONObject, after: Int = 0): Int {
        var n = 0
        for (name in ALL.keys) if (since(name) > after && !all.has(name)) {
            all.put(name, json(name))
            n++
        }
        return n
    }
}
