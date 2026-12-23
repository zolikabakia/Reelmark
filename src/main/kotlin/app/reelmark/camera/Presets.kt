package app.reelmark.camera

import org.json.JSONObject

/** Saved groups of camera and recording settings. A preset holds the value each setting has
 *  now, defaults included, so loading it always restores every one of them (#46).
 */
internal object Presets {
    val KEYS = listOf(Prefs.FPS, Prefs.SHUTTER_AUTO, Prefs.EXPOSURE_NS, Prefs.ISO_AUTO, Prefs.ISO,
            Prefs.WB_AUTO, Prefs.WB_K, Prefs.TINT, Prefs.CODEC, Prefs.QUALITY, Prefs.CLIP_SHAPE, Prefs.COLOR, Prefs.SHUTTER_ANGLE,
            Prefs.ANTIFLICKER, Prefs.AUDIO_SRC, Prefs.CHANNELS, Prefs.SAMPLE_RATE, Prefs.METER,
            Prefs.COLOUR_MODE, Prefs.LUT, Prefs.LUT_INTERP, Prefs.LUT_MEASURE, Prefs.LOOK_IN_PROXY,
            Prefs.BITRATE, Prefs.STILL_FORMAT, Prefs.STAB, Prefs.PROXY,
            Prefs.NOISE_MODE, Prefs.EDGE_MODE, Prefs.OIS_MODE, Prefs.ABERRATION_MODE, Prefs.TONEMAP_MODE)
    private val BOOLS = setOf(Prefs.SHUTTER_AUTO, Prefs.ISO_AUTO, Prefs.WB_AUTO, Prefs.SHUTTER_ANGLE, Prefs.LOOK_IN_PROXY,
            Prefs.STAB, Prefs.PROXY)
    private val INTS = setOf(Prefs.FPS, Prefs.ISO, Prefs.WB_K, Prefs.TINT)
    private val LONGS = setOf(Prefs.EXPOSURE_NS)

    /** Every preset setting's current (effective) value. */
    fun snapshot(): JSONObject {
        val p = JSONObject()
        for (k in KEYS) {
            when (k) {
                in BOOLS -> p.put(k, Prefs.bool(k))
                in INTS -> p.put(k, Prefs.integer(k))
                in LONGS -> p.put(k, Prefs.lng(k))
                else -> p.put(k, Prefs.str(k))
            }
        }
        return p
    }

    /** Restore a preset, each value with its setting's own type. */
    fun apply(p: JSONObject) {
        val e = Prefs.edit()
        for (k in KEYS) {
            if (!p.has(k)) continue
            when (k) {
                in BOOLS -> e.putBoolean(k, p.optBoolean(k))
                in INTS -> e.putInt(k, p.optInt(k))
                in LONGS -> e.putLong(k, p.optLong(k))
                else -> e.putString(k, p.optString(k))
            }
        }
        e.apply()
    }
}
