package app.reelmark.camera

import org.json.JSONObject

/** Photo and Video keep their own settings (#273): the exposure, white balance, focus and
 *  monitoring choices both modes have are saved for the mode being left and the other mode's
 *  are put back. Plain Kotlin over Prefs, unit-tested. */
object ModeSettings {
    enum class Mode(val key: String, val title: String) {
        PHOTO("photo", "Photo"), VIDEO("video", "Video");

        companion object {
            fun of(key: String) = if (key == PHOTO.key) PHOTO else VIDEO
        }
    }

    /** The settings each mode keeps for itself. */
    val KEYS = listOf(
            Prefs.SHUTTER_AUTO, Prefs.EXPOSURE_NS, Prefs.SHUTTER_LOCK, Prefs.ISO_AUTO, Prefs.ISO, Prefs.ISO_LOCK,
            Prefs.WB_AUTO, Prefs.WB_K, Prefs.WB_LOCK, Prefs.TINT, Prefs.EV, Prefs.FOCUS_AUTO, Prefs.FOCUS_DIST,
            Prefs.AE_LOCK, Prefs.T_FALSE, Prefs.T_SAFE, Prefs.T_GUIDES, Prefs.T_GRID, Prefs.T_PEAK, Prefs.T_ZEBRA,
            Prefs.SHOW_HISTOGRAM, Prefs.LEVEL_STYLE, Prefs.LEVEL_ON)

    fun stateKey(m: Mode) = "mode_state_" + m.key

    fun current(): Mode = Mode.of(Prefs.str(Prefs.CAPTURE_MODE))

    /** The mode's settings as they are now, as JSON. */
    fun snapshot(): JSONObject {
        val o = JSONObject()
        val all = Prefs.sp.all
        for (k in KEYS) all[k]?.let { o.put(k, it) }
        return o
    }

    /** The settings kept as floats, longs and ints (the rest are booleans, or text): each goes
     *  back with its own type whatever JSON made of it (0.0 reads back as an integer). */
    private val FLOATS = setOf(Prefs.FOCUS_DIST)
    private val LONGS = setOf(Prefs.EXPOSURE_NS)
    private val INTS = setOf(Prefs.ISO, Prefs.WB_K, Prefs.TINT, Prefs.EV)
    private val STRINGS = setOf(Prefs.LEVEL_STYLE)

    /** Puts a snapshot back: keys it doesn't hold go back to their defaults, so a mode never
     *  inherits the other mode's manual values. */
    fun restore(o: JSONObject) {
        val ed = Prefs.edit()
        for (k in KEYS) {
            if (!o.has(k)) {
                ed.remove(k)
                continue
            }
            when (k) {
                in FLOATS -> ed.putFloat(k, o.optDouble(k, 0.0).toFloat())
                in LONGS -> ed.putLong(k, o.optLong(k))
                in INTS -> ed.putInt(k, o.optInt(k))
                in STRINGS -> ed.putString(k, o.optString(k))
                else -> ed.putBoolean(k, o.optBoolean(k))
            }
        }
        ed.apply()
    }

    /** Settings an earlier 0.5.0 build put back with the wrong type (a float saved as an int)
     *  are given their own type again, before anything reads them. */
    fun repairTypes() {
        val all = Prefs.sp.all
        val ed = Prefs.edit()
        var n = 0
        for (k in FLOATS) (all[k] as? Number)?.takeIf { it !is Float }?.let { ed.putFloat(k, it.toFloat()); n++ }
        for (k in LONGS) (all[k] as? Number)?.takeIf { it !is Long }?.let { ed.putLong(k, it.toLong()); n++ }
        for (k in INTS) (all[k] as? Number)?.takeIf { it !is Int }?.let { ed.putInt(k, it.toInt()); n++ }
        if (n > 0) ed.apply()
    }

    /** Switches to [to]: the current mode's settings are kept under its name and [to]'s are
     *  put back (the first time, [to] starts from the defaults). False if already in [to]. */
    fun switchTo(to: Mode): Boolean {
        val from = current()
        if (from == to) return false
        Prefs.put(stateKey(from), snapshot().toString())
        val saved = Prefs.sp.getString(stateKey(to), null)
        restore(saved?.let { runCatching { JSONObject(it) }.getOrNull() } ?: JSONObject())
        Prefs.put(Prefs.CAPTURE_MODE, to.key)
        return true
    }
}
