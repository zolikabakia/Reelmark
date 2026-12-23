package app.reelmark.camera

/** Keeps the stored frame rate, ISO and shutter within what a lens can do. Used on a lens switch
 *  and whenever the settings are replaced as a whole (start-up, preset, Reset). Plain Kotlin,
 *  unit-tested (#56, #80).
 */
internal object LensLimits {
    /** Clamp FPS, ISO and shutter (no longer than one frame) to [l]; returns true if the frame
     *  rate changed. [allowed]: the frame rates the ruler offers (the lens's ranges that the
     *  engine also has a video profile for), so the stored rate is always one of them (#126);
     *  null or empty = the lens's own ranges only (before the camera is open). */
    fun clampToLens(l: LensCatalog.Lens?, allowed: List<Int>? = null): Boolean {
        if (l == null)
            return false
        val fps = Prefs.integer(Prefs.FPS)
        val fpsOk = if (!allowed.isNullOrEmpty()) LensCatalog.closestFps(allowed, fps) else l.closestFps(fps)
        val maxExp = minOf(l.expMax, 1_000_000_000L / fpsOk)
        Prefs.edit().putInt(Prefs.FPS, fpsOk)
                .putInt(Prefs.ISO, Prefs.integer(Prefs.ISO).coerceIn(l.isoMin, maxOf(l.isoMin, l.isoMax)))
                .putLong(Prefs.EXPOSURE_NS, Prefs.lng(Prefs.EXPOSURE_NS).coerceIn(l.expMin, maxOf(l.expMin, maxExp)))
                .apply()
        return fpsOk != fps
    }
}
