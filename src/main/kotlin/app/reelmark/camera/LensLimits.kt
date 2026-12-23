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
        // a high-speed rate the lens lists stays (0.5.2: real-phone run 3's 120 and 240 fps were
        // brought down to 60 here, before the camera had even opened)
        // (the lens's capability list is read here only for a rate above its normal ones: at
        // start-up it may not have been read yet)
        val hs = if (allowed.isNullOrEmpty() && fps > l.closestFps(fps)) l.caps.highSpeedFps() else emptyList()
        val fpsOk = fpsFor(fps, allowed, hs) { l.closestFps(it) }
        val maxExp = minOf(l.expMax, 1_000_000_000L / fpsOk)
        Prefs.edit().putInt(Prefs.FPS, fpsOk)
                .putInt(Prefs.ISO, Prefs.integer(Prefs.ISO).coerceIn(l.isoMin, maxOf(l.isoMin, l.isoMax)))
                .putLong(Prefs.EXPOSURE_NS, Prefs.lng(Prefs.EXPOSURE_NS).coerceIn(l.expMin, maxOf(l.expMin, maxExp)))
                .apply()
        return fpsOk != fps
    }

    /** The frame rate to keep: one the ruler offers ([allowed], with the camera open), else a
     *  high-speed rate the lens lists ([highSpeed]), else the closest of the lens's own ranges.
     *  Pure; unit-tested. */
    fun fpsFor(fps: Int, allowed: List<Int>?, highSpeed: List<Int>, closest: (Int) -> Int): Int = when {
        !allowed.isNullOrEmpty() -> LensCatalog.closestFps(allowed, fps)
        fps in highSpeed -> fps
        else -> closest(fps)
    }
}
