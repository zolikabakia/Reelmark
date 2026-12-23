package app.reelmark.camera

import app.reelmark.camera.rec.Formats

/** What kind of take the next press records (0.5.0): through the GPU pipeline, or straight
 *  from the camera into the encoder (a "direct take", #261), at normal speed, in slow motion
 *  (#162) or as a timelapse. Plain Kotlin, unit-tested. */
object TakeKind {
    /** Whether the take goes straight from the camera to the encoder's own surface:
     *  - always for slow motion: a constrained high-speed session has room for the preview and
     *    one recording surface only, so the GPU pipeline can't ride it (#162);
     *  - for HEVC 10-bit and HLG with no look or log, where the GPU can't record them (no
     *    10-bit recordable surfaces, or no HLG tag): the camera writes the encoder's surface itself
     *    (the test phone has no 10-bit EGL config, #260, #261);
     *  - never in the Photo mode. [allowed]: Settings > Straight from the camera (on by default). */
    fun direct(photo: Boolean, highSpeed: Boolean, codec: Formats.VideoCodec, noLook: Boolean, allowed: Boolean,
               gpuTenBit: Boolean, gpuHlg: Boolean, forTest: Boolean = false): Boolean = when {
        photo -> false
        highSpeed -> true
        forTest -> true
        !allowed || !noLook -> false
        codec == Formats.VideoCodec.HDR_HLG -> !(gpuTenBit && gpuHlg)
        codec == Formats.VideoCodec.HEVC10 -> !gpuTenBit
        else -> false
    }

    /** What a direct take can't do, for the person (Settings and the first take). */
    const val DIRECT_NOTE = "Straight from the camera: no proxy, no stills during the take, no look; " +
            "the clip is the camera's full frame, turned by its orientation tag"

    /** The rate the camera runs at and the rate the file plays at. Slow motion: the camera's
     *  high-speed rate, played at [playFps] (so 240 at 30 plays 8x slower) or at its own rate
     *  ([playFps] 0, for an editor to slow down). Timelapse: a frame every [lapseS] seconds,
     *  played at [fps]. Otherwise both are [fps]. */
    fun rates(fps: Int, highSpeed: Boolean, playFps: Int, lapseS: Double): Pair<Double, Int> = when {
        highSpeed -> fps.toDouble() to (if (playFps > 0) minOf(playFps, fps) else fps)
        lapseS > 0 -> 1.0 / lapseS to fps
        else -> fps.toDouble() to fps
    }

    /** Sound: none in a timelapse or slowed slow motion (it wouldn't match the picture). */
    fun withSound(captureRate: Double, playFps: Int) = kotlin.math.abs(captureRate - playFps) < 0.5

    /** How many times slower (above 1) or faster (below 1) the take plays than it happened. */
    fun speed(captureRate: Double, playFps: Int): Double = captureRate / playFps

    /** Timelapse intervals offered, seconds between frames (0 = off). */
    val LAPSE_S = doubleArrayOf(0.0, 0.5, 1.0, 2.0, 5.0, 10.0, 30.0)

    /** The high-speed rates a lens's list offers above [normalMax] (120, 240 ...). */
    fun highSpeedRates(hsFps: List<Int>, normalMax: Int): List<Int> = hsFps.filter { it > normalMax }.distinct().sorted()
}
