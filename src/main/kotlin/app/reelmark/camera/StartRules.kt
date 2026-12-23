package app.reelmark.camera

/** What a new start of the app keeps and what it doesn't (0.5.1, real-phone run 2): an AE/AF lock
 *  from a long press, the AE lock and the torch are momentary and never survive a restart (the
 *  run's every take after one long press was recorded at a locked, dark exposure); a manual
 *  exposure is a setting and stays, but is said at the start. Plain Kotlin, unit-tested. */
object StartRules {
    /** Clears the locks a closed app left behind; focus goes back to what it was before the lock.
     *  Returns what was cleared, for the log (empty: nothing). */
    fun clearLocks(): List<String> {
        val cleared = ArrayList<String>()
        val ed = Prefs.edit()
        if (Prefs.bool(Prefs.AEAF_LOCKED)) {
            ed.putBoolean(Prefs.FOCUS_AUTO, Prefs.sp.getBoolean(Prefs.AEAF_BEFORE_FOCUS, true))
            ed.putBoolean(Prefs.AEAF_LOCKED, false)
            cleared += "AE/AF lock"
        }
        if (Prefs.bool(Prefs.AE_LOCK)) cleared += "AE lock"
        if (Prefs.bool(Prefs.TORCH)) cleared += "torch"
        ed.putBoolean(Prefs.AE_LOCK, false).putBoolean(Prefs.TORCH, false).apply()
        return cleared
    }

    /** The note shown at the start when the exposure is manual, or null when it is automatic. */
    fun manualNote(isoAuto: Boolean, shutterAuto: Boolean, iso: Int, shutter: String): String? =
            if (isoAuto && shutterAuto) null
            else "Manual exposure from last time: ISO $iso, shutter $shutter (Exposure > A for automatic)"
}
