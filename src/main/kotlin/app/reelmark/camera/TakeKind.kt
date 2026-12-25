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
     *  - never in the Photo mode, nor for a timelapse ([lapse], 0.5.2): its frames are picked by
     *    the GPU pipeline, as the test phone's recorder ignored its own frame dropping (run 3).
     *  [allowed]: Settings > Straight from the camera (on by default). */
    fun direct(photo: Boolean, highSpeed: Boolean, codec: Formats.VideoCodec, noLook: Boolean, allowed: Boolean,
               gpuTenBit: Boolean, gpuHlg: Boolean, forTest: Boolean = false, lapse: Boolean = false, zoomed: Boolean = false): Boolean = when {
        photo -> false
        highSpeed -> true
        lapse -> false
        zoomed -> false   // Reelmark's own zoom crops in the pipeline (1.3.0, #498)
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

    /** The conversion what an HLG take derives (its proxy, its stills) gets when the look or log
     *  isn't already converting the picture (1.1.8, #471): with the session in HLG10 the camera's
     *  pixels are HLG, and the proxy is tagged BT.709 and stills sRGB, so they are turned into
     *  Rec.709 SDR (they looked flat and pale); else nothing. Pure; unit-tested. */
    fun derivedConvert(codec: app.reelmark.camera.rec.Formats.VideoCodec?, sessionRange: Long,
                       planConvert: app.reelmark.camera.colour.ColourPlan.Convert = app.reelmark.camera.colour.ColourPlan.Convert.NONE):
            app.reelmark.camera.colour.ColourPlan.Convert = when {
        planConvert != app.reelmark.camera.colour.ColourPlan.Convert.NONE -> planConvert
        sessionRange == RANGE_HLG10 && (codec == null || codec == app.reelmark.camera.rec.Formats.VideoCodec.HDR_HLG) ->
            app.reelmark.camera.colour.ColourPlan.Convert.HLG_TO_709
        else -> app.reelmark.camera.colour.ColourPlan.Convert.NONE
    }

    /** Camera dynamic range profiles (DynamicRangeProfiles): HLG10, HDR10, HDR10+. */
    const val RANGE_HLG10 = 2L
    const val RANGE_HDR10 = 4L
    const val RANGE_HDR10_PLUS = 8L

    /** Fractional rates (1.1.0, #299): 23.976, 29.97, 47.952, 59.94 and 119.88 fps are the whole
     *  rates slowed by 1000/1001. MediaRecorder takes whole rates only, so the camera runs at the
     *  whole rate and the GPU pipeline keeps about one frame per 1001/(1000 fps) s and stamps the
     *  kept frames exactly that far apart: one frame in 1001 is left out, and the clip stays in
     *  step with its sound. The frame interval in ns, or 0 when [on] is off or [fps] has no
     *  fractional rate. Pure; unit-tested. */
    fun fractionalPace(fps: Int, on: Boolean): Long =
            if (on && fps in FRACTIONAL_BASES) 1_000_000_000L * 1001 / (fps * 1000L) else 0L

    /** A paced frame's presentation time (#299): always on the grid of [pace] steps from the first
     *  frame ([last] = the last stamp, -1 for the first, which takes the camera's own time [ts]).
     *  Normally one step after the last; when the camera falls behind the pace (a slow camera, a
     *  stall, a pause) as many whole steps as bring the stamp within 3/4 of a step of the real time,
     *  so the picture never drifts from the sound and every step is a whole frame. The emulator's
     *  camera gives 16 fps when asked for 24: without this its 23.976 clip drifted and jumped back
     *  (2026-12-24). Pure; unit-tested. */
    fun paceStamp(last: Long, ts: Long, pace: Long): Long {
        if (last < 0 || pace <= 0) return ts
        val steps = maxOf(1L, ((ts - last).toDouble() / pace + 0.25).toLong())
        return last + steps * pace
    }

    /** One camera frame at a fractional rate (#299; 1.1.1, #394): kept or not, and its stamp. Given
     *  the next frame's due time [due] and the last stamp [last] (both -1 at the start), returns the
     *  new due time and the stamp, or null when the frame is left out. After a stall the stamp may
     *  take several steps; the due time then starts again one step after that stamp, so keeping and
     *  stamping stay on one grid and the picture stays within half a frame of real time. Pure;
     *  unit-tested. */
    fun paceFrame(due: Long, last: Long, ts: Long, pace: Long): LongArray? {
        val keepDue = lapseKeep(due, ts, pace, pace / 2) ?: return null
        var stamp = paceStamp(last, ts, pace)
        val steps = if (last < 0 || pace <= 0) 1L else (stamp - last) / pace
        if (steps > 1) {
            // after a stall: the grid slot nearest the real time, and the keeping from there
            stamp = last + maxOf(2L, Math.round((ts - last).toDouble() / pace)) * pace
            return longArrayOf(stamp + pace, stamp)
        }
        return longArrayOf(keepDue, stamp)
    }

    /** The whole rates that have a fractional one. */
    val FRACTIONAL_BASES = setOf(24, 30, 48, 60, 120)

    /** A frame rate as shown ("23.976", "29.97", "24"). Pure; unit-tested. */
    fun rateLabel(fps: Int, fractional: Boolean): String = if (!fractional || fps !in FRACTIONAL_BASES) fps.toString()
    else when (fps) { 24 -> "23.976"; 30 -> "29.97"; 48 -> "47.952"; 60 -> "59.94"; else -> "119.88" }

    /** The 10-bit profiles a direct take may ask for: those a plain HEVC Main 10 encoder
     *  records as they are. Dolby Vision profiles are left out: they need the maker's own
     *  metadata in the stream, which Android's HEVC encoder doesn't write. */
    private val DIRECT_TEN_BIT = listOf(RANGE_HLG10, RANGE_HDR10, RANGE_HDR10_PLUS)

    /** The dynamic range profile a direct take asks of the camera (0.5.2, real-phone run 3: the
     *  camera was never asked for 10 bits, so a "10-bit" take held 8-bit pictures):
     *  - HLG: HLG10, where the lens lists it;
     *  - HEVC 10-bit: the camera's recommended 10-bit profile ([recommended]) where it is one
     *    of [DIRECT_TEN_BIT] and listed, else the first of those the lens lists;
     *  - slow motion ([highSpeed]) and 8-bit codecs: none (0, the camera's 8-bit picture).
     *  [listed]: the lens's REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES. Pure; unit-tested. */
    fun directRange(codec: Formats.VideoCodec, highSpeed: Boolean, listed: LongArray, recommended: Long): Long = when {
        highSpeed -> 0L
        codec == Formats.VideoCodec.HDR_HLG -> if (RANGE_HLG10 in listed) RANGE_HLG10 else 0L
        codec == Formats.VideoCodec.HEVC10 ->
            if (recommended in DIRECT_TEN_BIT && recommended in listed) recommended
            else DIRECT_TEN_BIT.firstOrNull { it in listed } ?: 0L
        else -> 0L
    }

    /** The lens gives a 10-bit picture a direct take can record (any of [DIRECT_TEN_BIT]). */
    fun tenBitCamera(listed: LongArray): Boolean = DIRECT_TEN_BIT.any { it in listed }

    /** The capture rate given to Android's recorder (0.5.2): a timelapse's frames are picked by
     *  the pipeline (one per interval, stamped at the play rate, [lapseKeep]), so the recorder
     *  gets them at [fps] and drops nothing itself (the test phone's recorder kept every frame and
     *  squeezed them, run 3); slow motion keeps its high capture rate, so the recorder stretches
     *  the take to play at [fps]. Pure; unit-tested. */
    fun recorderCaptureRate(captureRate: Double, fps: Int): Double =
            if (captureRate <= 0 || captureRate < fps - 0.01) fps.toDouble() else captureRate

    /** Whether the camera may keep its extra output (#331, #332): the pipeline's own surface while
     *  a video session wants it, or this screen's direct take's encoder surface while that take is
     *  prepared; anything else (a released recorder's surface, or any surface in the Photo mode)
     *  is let go. Pure; unit-tested. */
    fun keepsExtraSurface(isPipeline: Boolean, isOwnDirect: Boolean, directPrepared: Boolean, videoSession: Boolean): Boolean =
            videoSession && (isPipeline || (isOwnDirect && directPrepared))

    /** The rate an encoder must take for a take (#346): slow motion is fed its capture rate (240),
     *  not the 30 it plays at. Pure; unit-tested. */
    fun encoderFps(fps: Int, captureRate: Double): Int = maxOf(fps, kotlin.math.ceil(captureRate).toInt())

    /** Whether a take's clip plays vertical (#333): a pipeline clip by its size, a direct take
     *  (always the camera's landscape frame) by its orientation tag. Pure; unit-tested. */
    fun playsVertical(width: Int, height: Int, direct: Boolean, rotation: Int): Boolean =
            if (direct) ((rotation % 360) + 360) % 180 == 90 else height > width

    /** A prepared direct take whose orientation tag no longer matches how the phone is held must
     *  be prepared again before it records (#334: turned to the other landscape side it played
     *  upside down). Pure; unit-tested. */
    fun directNeedsPrepare(preparedRotation: Int, nowRotation: Int, recording: Boolean): Boolean =
            !recording && ((preparedRotation - nowRotation) % 360 + 360) % 360 != 0

    /** A direct take can start only once the camera's session carries its own prepared surface
     *  ([prepared] the same object as [session], #359): before, the start failed and the take was
     *  thrown away. Pure; unit-tested. */
    fun directStartable(prepared: Any?, session: Any?): Boolean = prepared != null && prepared === session

    /** Whether the picture box stands upright before the press (#362): a direct take records the
     *  camera's frame turned by its tag whatever Clip shape says, so the box follows that tag
     *  ([directRotation]); a pipeline take follows Clip shape ([shapeVertical]). Pure; unit-tested. */
    fun boxVertical(direct: Boolean, directRotation: Int, shapeVertical: Boolean): Boolean =
            if (direct) playsVertical(0, 0, true, directRotation) else shapeVertical

    /** What a press on the direct route does (#370). */
    enum class DirectPress { START, WAIT_AND_REBUILD, REPREPARE, FAILED }

    /** The press on the direct route (#370): start when the prepared take's surface is in the
     *  camera's session; a prepared take whose surface isn't (a session rebuild that failed or
     *  hasn't come) is offered to the session again, and a take still being built is waited for:
     *  WAIT_AND_REBUILD; nothing prepared nor in flight: REPREPARE, or FAILED with the last reason
     *  (which prepares again too). Pure; unit-tested. */
    fun directPress(prepared: Boolean, inSession: Boolean, building: Boolean, failure: String?): DirectPress = when {
        prepared && inSession -> DirectPress.START
        prepared || building -> DirectPress.WAIT_AND_REBUILD
        failure != null -> DirectPress.FAILED
        else -> DirectPress.REPREPARE
    }

    /** The one note when takes start to go straight from the camera (#369: two notes in a row,
     *  and the second hid the first): what the route lacks, and that Clip shape doesn't apply when
     *  it isn't 'Follow how the phone is held' ([shapeAuto]). Pure; unit-tested. */
    fun directNote(highSpeed: Boolean, shapeAuto: Boolean): String =
            (if (highSpeed) "Slow motion: straight from the camera, no look or proxy"
            else "10-bit straight from the camera: no look, proxy or stills during the take") +
                    if (shapeAuto) "" else ". The clip follows how the phone is held, not Clip shape"

    /** Why the Still tool takes no still now (#335), or null: while takes go straight from the
     *  camera, or the session doesn't feed the pipeline, its last frame would be old or black. */
    fun stillRefusal(direct: Boolean, sessionFeedsPipeline: Boolean, needsPipeline: Boolean = true): String? = when {
        // a DNG still comes from its own RAW photo session, never the pipeline (#361)
        !needsPipeline -> null
        direct -> "No stills with takes straight from the camera"
        !sessionFeedsPipeline -> "No still: the picture isn't reaching the pipeline yet"
        else -> null
    }

    /** A timelapse's frame interval in ns for [captureRate] below [fps] (0 = not a timelapse). */
    fun lapseIntervalNs(captureRate: Double, fps: Int): Long =
            if (captureRate > 0 && captureRate < fps - 0.01) (1e9 / captureRate).toLong() else 0L

    /** Timelapse pacing (0.5.2): whether the camera frame at [now] (ns) is kept, given the time
     *  the next one is [due] (-1: none kept yet, the first is). Returns the next due time if
     *  kept, else null. Due times step by [interval], so the pace doesn't drift with the camera's
     *  frame times; after a gap of a whole interval or more (a pause) it starts again from [now].
     *  Pure; unit-tested. */
    fun lapseKeep(due: Long, now: Long, interval: Long, slack: Long = 0): Long? = when {
        due < 0 -> now + interval
        now < due - slack -> null
        now - due >= interval -> now + interval
        else -> due + interval
    }
}
