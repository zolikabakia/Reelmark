package app.reelmark.camera.colour

/** Which LUT the colour pipeline has, kept apart from the loader threads (pure; unit-tested,
 *  #160). Loads finish in any order; only a result for the LUT wanted now counts, so a late result
 *  for an older choice never replaces or clears the current one. */
class LutState {
    var wanted: String? = null
        private set
    private var loadedId: String? = null
    private var loaded: Lut? = null

    fun want(id: String?) {
        wanted = id
    }

    /** A loader's result; ignored (false) unless it is for the LUT wanted now. */
    fun result(id: String, lut: Lut?): Boolean {
        if (id != wanted) return false
        loadedId = id
        loaded = lut
        return true
    }

    /** [id]'s file was deleted (or replaced): its table is dropped, so the next file of that name
     *  is loaded afresh, never the old table (#186). */
    fun forget(id: String) {
        if (loadedId == id) {
            loadedId = null
            loaded = null
        }
    }

    /** [id] was loaded and couldn't be read: a new choice of it tries again (#200). */
    fun failedFor(id: String): Boolean = loadedId == id && loaded == null

    /** The wanted LUT, once loaded. */
    val current: Lut? get() = if (loadedId == wanted) loaded else null

    /** The wanted LUT was loaded and couldn't be read. */
    val failed: Boolean get() = wanted != null && loadedId == wanted && loaded == null

    /** The wanted LUT hasn't been loaded yet. */
    val needsLoad: Boolean get() = wanted != null && loadedId != wanted

    companion object {
        /** Why a press must not start a take now, or null: "Look in clip" records the LUT from
         *  the first frame, so the take waits until the GPU has the table ([uploaded]). [proxy]:
         *  the prepared take really has a proxy (#215), not just the Proxy setting. */
        fun refusal(plan: ColourPlan, failed: Boolean, uploaded: Boolean, title: String?, proxy: Boolean = false): String? = when {
            // a proxy that carries the look needs the table from the first frame too (#212)
            !plan.lutAtPress(proxy) -> null
            failed && plan.recordLut -> "The LUT ${title ?: ""} can't be read: choose another for 'Look in clip'"
            // a LUT only the proxy wants never blocks the main take: the proxy records without it
            // and [proxyWarning] says so (#214)
            failed -> null
            !uploaded -> "The look is still loading: press again in a moment"
            else -> null
        }

        /** The warning for a take whose proxy wanted a LUT that can't be read, or null (#214). */
        fun proxyWarning(plan: ColourPlan, failed: Boolean, title: String?, proxy: Boolean): String? =
                if (failed && proxy && !plan.recordLut && plan.proxyLut)
                    "The LUT ${title ?: ""} can't be read: the proxy records without the look"
                else null

        /** The take's colour note: a LUT is named only when it is really on the GPU; with a
         *  proxy that carries it, the note says so (#212). */
        fun note(plan: ColourPlan, uploaded: Boolean, title: String?, proxy: Boolean = false): String =
                plan.describe(if (uploaded) title else null, proxy)
    }
}
