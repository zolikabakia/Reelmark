package app.reelmark.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Point
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.MotionEvent
import app.reelmark.camera.rec.ClipRecorder
import net.sourceforge.opencamera.cameracontroller.CameraController
import net.sourceforge.opencamera.cameracontroller.RawImage
import net.sourceforge.opencamera.preview.ApplicationInterface
import net.sourceforge.opencamera.preview.BasicApplicationInterface
import java.io.File
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Tells Open Camera's Preview engine what the user chose, and passes its events to the screen.
 *  Reelmark is video-only: the engine always runs in video mode. Where the engine's own
 *  defaults (BasicApplicationInterface) already fit, they are not repeated here.
 */
class CineAppInterface internal constructor(private val activity: CineActivity, private val listener: Listener) : BasicApplicationInterface() {

    /** What the activity hears about. */
    interface Listener {
        fun onCameraSetup()
        fun onCameraFailed(message: String)
        fun onDrawOverlay(canvas: Canvas)
        fun onPreviewTouch(event: MotionEvent)
        fun onZoomGesture(zoom: Int)
    }

    override fun getContext(): Context = activity

    override fun useCamera2() = true

    // ---- where clips go ----

    // Clips are written by Reelmark's own recorder (rec/ClipRecorder); the engine's video-file
    // methods below are required by its interface but never called.

    override fun createOutputVideoMethod() = ApplicationInterface.VideoMethod.MEDIASTORE

    override fun createOutputVideoFile(extension: String?): File = throw IOException("the engine does not record in Reelmark")

    override fun createOutputVideoSAF(extension: String?): Uri = throw IOException("the engine does not record in Reelmark")

    override fun createOutputVideoMediaStore(extension: String?): Uri = throw IOException("the engine does not record in Reelmark")

    override fun createOutputVideoUri(): Uri? = null

    /** The newest position heard while the camera screen was open (#62). */
    @Volatile
    private var live: Location? = null
    /** The position the prepared clip was last rebuilt for (#128). */
    private var applied: Location? = null
    private val locListener = LocationListener { onLocation(it) }
    private var listening = false

    private fun onLocation(l: Location) {
        live = l
        // moved far enough to matter: the prepared clip takes the new position now, not at the
        // next 30 s check (#62); cheap when nothing changed
        val was = applied
        if (was == null || movedEnough(was.distanceTo(l), maxOf(l.accuracy, was.accuracy))) {
            applied = l
            activity.prepareRecorder()
        }
    }

    private fun hasFineLocation() =
            activity.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

    private fun locationManager() = activity.getSystemService(LocationManager::class.java)

    /** Listen for positions while the camera screen is open and locations are saved: the last
     *  known position alone is empty or old when no other app asks for one (#62). GPS only, so
     *  nothing about the phone's surroundings leaves it (#112). */
    fun startLocation() {
        if (listening || !Prefs.bool(Prefs.SAVE_LOCATION) || !hasFineLocation())
            return
        try {
            val lm = locationManager() ?: return
            // every provider, enabled or not: registered on GPS while system location is off,
            // the fixes start as soon as it is turned on (#140)
            for (p in providersToUse(lm.getProviders(false))) {
                lm.requestLocationUpdates(p, 10_000L, 50f, locListener, Looper.getMainLooper())
                listening = true
            }
        } catch (e: SecurityException) {
            Log.w("Reelmark", "no location updates", e)
        } catch (e: IllegalArgumentException) {
            Log.w("Reelmark", "no location updates", e)
        }
    }

    fun stopLocation() {
        if (!listening)
            return
        listening = false
        try {
            locationManager()?.removeUpdates(locListener)
        } catch (_: RuntimeException) {
            // already removed
        }
    }

    override fun getLocation(): Location? {
        if (!Prefs.bool(Prefs.SAVE_LOCATION) || !hasFineLocation())
            return null
        // the live GPS fix and GPS's last known one: the most accurate recent one, none if
        // both are old (a days-old position is not written into a clip, #128)
        var last: Location? = null
        try {
            val lm = locationManager()
            if (lm != null)
                for (p in providersToUse(lm.getProviders(true)))
                    last = lm.getLastKnownLocation(p)
        } catch (_: SecurityException) {
            // no permission any more: only what was heard live
        }
        val c = arrayOf(live, last)
        val pick = pickFix(LongArray(2) { i -> c[i]?.let { ageMs(it) } ?: -1 },
                FloatArray(2) { i -> c[i]?.takeIf { it.hasAccuracy() }?.accuracy ?: 0f })
        return if (pick >= 0) c[pick] else null
    }

    override fun getGeotaggingPref() = Prefs.bool(Prefs.SAVE_LOCATION)

    // ---- camera and lens ----

    override fun getCameraIdPref() = activity.currentLens?.cameraIndex ?: 0

    override fun getCameraIdSPhysicalPref(): String? = activity.currentLens?.physicalId

    override fun setCameraIdPref(cameraId: Int, cameraIdSPhysical: String?) {
        Prefs.edit().putInt(Prefs.CAMERA_ID, cameraId).putString(Prefs.PHYSICAL_ID, cameraIdSPhysical ?: "").apply()
    }

    // video, except for the moment a DNG still is taken in the engine's photo mode, and in the
    // Photo mode (#273), whose long exposures stack the video session's frames
    override fun isVideoPref() = !activity.stills.wantRaw && (!activity.photo.on || activity.photo.wantsVideoSession())

    override fun getFocusPref(is_video: Boolean) = when {
        !Prefs.bool(Prefs.FOCUS_AUTO) -> "focus_mode_manual2"
        is_video -> "focus_mode_continuous_video"
        else -> "focus_mode_continuous_picture"
    }

    // ---- the Photo mode's pictures (#273): the engine's photo mode, full size ----

    private val photoNow get() = activity.photo.on && !activity.photo.wantsVideoSession() && !activity.stills.wantRaw

    override fun getCameraResolutionPref(constraints: ApplicationInterface.CameraResolutionConstraints?): android.util.Pair<Int, Int>? {
        if (!activity.photo.on) return null
        val sizes = try {
            activity.preview.getSupportedPictureSizes(false)
        } catch (_: Exception) {
            return null
        }.filter { constraints == null || !constraints.has_max_mp || it.width * it.height <= constraints.max_mp }
                .map { intArrayOf(it.width, it.height) }
        val s = PhotoRules.pictureSize(sizes, activity.photo.aspect()) ?: return null
        return android.util.Pair(s[0], s[1])
    }

    override fun getImageQualityPref() = Prefs.integer(Prefs.JPEG_QUALITY).coerceIn(50, 100)

    override fun isExpoBracketingPref() = photoNow && activity.photo.drive().let { it == PhotoRules.Drive.BRACKET || it == PhotoRules.Drive.HDR }

    override fun getExpoBracketingNImagesPref() = activity.photo.bracketCount()

    override fun getExpoBracketingStopsPref() = PhotoRules.engineStops(activity.photo.bracketCount(), activity.photo.bracketStep())

    override fun isCameraBurstPref() = photoNow && activity.photo.drive() == PhotoRules.Drive.BURST

    override fun getBurstNImages() = Prefs.integer(Prefs.BURST_N).coerceIn(2, 50)

    override fun getBurstForNoiseReduction() = false

    // a held burst's next capture waits while the photo thread has too many pictures to save (1.4.3, #557: memory)
    override fun imageQueueWouldBlock(n_raw: Int, n_jpegs: Int) = activity.photo.holdQueueFull(n_jpegs)

    override fun onCaptureStarted() = activity.photo.onCaptureStarted()

    /** The engine closed the camera (#469): a press being taken in the Photo mode ends. */
    override fun cameraClosed() {
        super.cameraClosed()
        activity.photo.onCameraClosed()
    }

    override fun onPictureCompleted() {
        if (activity.photo.on && !activity.stills.wantRaw) activity.photo.onCompleted()
    }

    override fun onPhotoError() {
        if (activity.photo.on && !activity.stills.wantRaw) activity.photo.onError()
    }

    override fun getFocusDistancePref(is_target_distance: Boolean) = Prefs.flt(Prefs.FOCUS_DIST)

    override fun setFocusDistancePref(focus_distance: Float, is_target_distance: Boolean) = Prefs.put(Prefs.FOCUS_DIST, focus_distance)

    override fun getWhiteBalancePref(): String =
            if (Prefs.bool(Prefs.WB_AUTO)) CameraController.WHITE_BALANCE_DEFAULT else "manual"

    override fun getWhiteBalanceTemperaturePref() = Prefs.integer(Prefs.WB_K)

    override fun setWhiteBalanceTemperaturePref(t: Int) = Prefs.put(Prefs.WB_K, t)

    override fun getAntiBandingPref(): String = when (Prefs.str(Prefs.ANTIFLICKER)) {
        "off" -> "off"
        "50" -> "50hz"
        "60" -> "60hz"
        else -> CameraController.ANTIBANDING_DEFAULT
    }

    override fun getISOPref(): String =
            if (Prefs.bool(Prefs.ISO_AUTO) && Prefs.bool(Prefs.SHUTTER_AUTO)) CameraController.ISO_DEFAULT
            else activity.clampIso(Prefs.integer(Prefs.ISO)).toString()

    override fun getExposureTimePref() = activity.clampExposure(Prefs.lng(Prefs.EXPOSURE_NS))

    // setISOPref / setExposureTimePref keep the engine's empty defaults: the engine reports what
    // it applied, and manual values are stored by the screen itself

    override fun getExposureCompensationPref() = Prefs.integer(Prefs.EV)

    override fun setExposureCompensationPref(exposure: Int) = Prefs.put(Prefs.EV, exposure)

    override fun clearExposureCompensationPref() = Prefs.put(Prefs.EV, 0)

    override fun isFocusBracketingSourceAutoPref() = false

    override fun getAperturePref() = Prefs.flt(Prefs.APERTURE)

    override fun getZoomPref() = Prefs.integer(Prefs.ZOOM)

    override fun setZoomPref(zoom: Int) = Prefs.put(Prefs.ZOOM, zoom)

    override fun multitouchZoom(new_zoom: Int) = listener.onZoomGesture(new_zoom)

    // ---- video format ----

    override fun getVideoQualityPref() = Prefs.str(Prefs.QUALITY)

    override fun setVideoQualityPref(video_quality: String?) = Prefs.put(Prefs.QUALITY, video_quality ?: "")

    override fun getVideoFPSPref() = Prefs.integer(Prefs.FPS).toString()

    override fun getVideoStabilizationPref() = Prefs.bool(Prefs.STAB)

    override fun getRecordVideoOutputFormatPref() =
            if (Prefs.str(Prefs.CODEC) == "h264") "preference_video_output_format_mpeg4_h264"
            else "preference_video_output_format_mpeg4_hevc"

    // RM Log's curve when the colour pipeline uses it, else the Colour setting's (docs/COLOUR.md)
    override fun getVideoTonemapProfile(): CameraController.TonemapProfile = activity.colour.tonemapProfile()

    override fun getFaceDetectionPref() = Prefs.bool(Prefs.FACES) && (activity.currentLens?.faceDetection == true)   // one key at camera open (#194)

    // a DNG still: the engine's photo mode captures RAW beside its JPEG for that one picture; in
    // the Photo mode, the RAW formats (the RAW stream is part of the session only then)
    override fun getRawPref(): ApplicationInterface.RawPref {
        // the format a press really saves on this lens and drive (#329, #330)
        val photoRaw = photoNow && activity.photo.format().raw
        activity.rawInSession = photoRaw
        return if (activity.stills.wantRaw || photoRaw) ApplicationInterface.RawPref.RAWPREF_JPEG_DNG
        else ApplicationInterface.RawPref.RAWPREF_JPEG_ONLY
    }

    // the RAW reader holds a bracket's or burst's frames, not the engine's 2 (#329)
    override fun getMaxRawImages(): Int = activity.photo.maxRawImages()

    override fun onRawPictureTaken(raw_image: RawImage?, current_date: Date?): Boolean {
        raw_image?.let { if (activity.stills.wantRaw) activity.stills.onRaw(it) else activity.photo.onRaw(it) }
        return true
    }

    override fun getVideoLogProfileStrength() = 10f

    // photos follow how the phone is held (the engine's own sensor); clips their clip shape
    override fun getLockOrientationPref() = when {
        photoNow -> "none"
        activity.clipVertical() -> "portrait"
        else -> "landscape"
    }

    override fun getRecordAudioPref() = Prefs.str(Prefs.AUDIO_SRC) != "none" &&
            activity.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun getRecordAudioChannelsPref() = if (Prefs.str(Prefs.CHANNELS) == "mono") "audio_mono" else "audio_stereo"

    override fun getRecordAudioSourcePref() = when (Prefs.str(Prefs.AUDIO_SRC)) {
        "mic" -> "audio_src_mic"
        "unprocessed" -> "audio_src_unprocessed"
        "voice" -> "audio_src_voice_communication"
        "auto" -> "audio_src_default"
        else -> "audio_src_camcorder"
    }

    override fun getShowToastsPref() = false

    // the shutter sound for photos (#273); a take stays silent
    override fun getShutterSoundPref() = photoNow

    override fun getStartupFocusPref() = false

    override fun getDisplaySize(display_size: Point, exclude_insets: Boolean) {
        val b = activity.windowManager.currentWindowMetrics.bounds
        display_size.set(b.width(), b.height())
    }

    override fun isPreviewInBackground() = !activity.cameraTabVisible()

    // ---- events ----

    override fun cameraSetup() = listener.onCameraSetup()

    override fun touchEvent(event: MotionEvent) = listener.onPreviewTouch(event)

    // Recording is done by Reelmark's own recorder (rec/ClipRecorder), never by the engine's
    // MediaRecorder path, so the engine's video callbacks keep their empty defaults.

    override fun onFailedStartPreview() = listener.onCameraFailed("The camera preview did not start")

    override fun onCameraError() = listener.onCameraFailed("The camera stopped with an error")

    override fun onFailedReconnectError() = listener.onCameraFailed("The camera did not reconnect")

    override fun requestCameraPermission() = activity.showOnboarding()

    override fun needsStoragePermission() = false   // Android 11+: clips go through MediaStore, no storage permission needed

    override fun requestStoragePermission() = activity.showOnboarding()

    override fun requestRecordAudioPermission() {
        // recording without sound is allowed; the onboarding screen asks for the microphone
    }

    override fun onDrawPreview(canvas: Canvas) = listener.onDrawOverlay(canvas)

    override fun onPictureTaken(data: ByteArray?, current_date: Date?, location: Location?): Boolean {
        if (data != null && activity.photo.on && !activity.stills.wantRaw) activity.photo.onJpeg(data)
        return true
    }

    override fun onBurstPictureTaken(images: List<ByteArray>?, current_date: Date?, location: Location?): Boolean {
        if (images != null && activity.photo.on) activity.photo.onBurst(images)
        return true
    }

    override fun onRawBurstPictureTaken(raw_images: List<RawImage>?, current_date: Date?): Boolean {
        if (raw_images != null) {
            if (activity.photo.on) activity.photo.onRawBurst(raw_images) else raw_images.forEach { it.close() }
        }
        return true
    }

    companion object {
        const val FOLDER = "Reelmark"

        /** A fix older than this isn't written into a clip (#128). */
        const val MAX_FIX_AGE_MS = 120_000L

        /** An older fix may win only if it is at most this much older than the newest (#141). */
        const val CLOSE_IN_TIME_MS = 30_000L

        /** Clip name: date and time, or reel / scene / take from the slate; down to the millisecond and
         *  never the same twice (1.1.1, #380: two shots in one second had the same name, so a JPEG of
         *  one and the DNG of the other made one tile, deleted together; a take's track files and its
         *  stills could meet another's, #379). */
        @Synchronized
        fun clipName(): String {
            val now = Date()
            val base = if (Prefs.str(Prefs.FILENAME) == "reel") {
                String.format(Locale.US, "%s%03d_S%02d_T%02d_%s", Prefs.str(Prefs.S_CAMERA),
                        Prefs.integer(Prefs.S_REEL), Prefs.integer(Prefs.S_SCENE), Prefs.integer(Prefs.S_TAKE),
                        SimpleDateFormat("HHmmss_SSS", Locale.US).format(now))
            } else "RM_" + SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(now)
            return uniqueName(base)
        }

        private var lastBase = ""
        private var repeats = 0

        /** [base], or base_2, base_3 ... when the last name had the same base (the same millisecond). */
        @Synchronized
        internal fun uniqueName(base: String): String {
            if (base == lastBase) return base + "_" + (++repeats + 1)
            lastBase = base
            repeats = 0
            return base
        }

        /** Positions come from the GPS receiver only: the network and fused providers send nearby
         *  Wi-Fi and cell data to an online location service, and Reelmark stays offline (#112).
         *  Plain Kotlin, unit-tested. */
        fun providersToUse(enabled: Collection<String>): List<String> =
                if (LocationManager.GPS_PROVIDER in enabled) listOf(LocationManager.GPS_PROVIDER) else emptyList()

        /** Which of several fixes to use; -1 for none (#128, #141). Fixes older than 2 minutes are
         *  never used. The newest wins, unless an older one is close in time (within 30 s) and more
         *  accurate, or the newest is much worse (over twice as uncertain and 50 m or more worse):
         *  so while moving, a fresh fix beats a sharper one from a minute or two ago. Ages in ms,
         *  accuracies in m (0 = unknown accuracy); unit-tested. */
        fun pickFix(ageMs: LongArray, accuracyM: FloatArray): Int {
            fun usable(i: Int) = ageMs[i] in 0..MAX_FIX_AGE_MS
            val newest = ageMs.indices.filter(::usable).minByOrNull { ageMs[it] } ?: return -1
            var best = newest
            var bestAcc = acc(accuracyM[newest])
            for (i in ageMs.indices) {
                if (i == newest || !usable(i))
                    continue
                val a = acc(accuracyM[i])
                val closeInTime = ageMs[i] - ageMs[newest] <= CLOSE_IN_TIME_MS
                // 'much worse': more than twice as uncertain and at least 50 m worse; a 15 m fix is
                // not much worse than a 5 m one, but a 400 m one is
                val newestMuchWorse = acc(accuracyM[newest]) > maxOf(2 * a, a + 50f)
                if ((closeInTime || newestMuchWorse) && a < bestAcc) {
                    best = i
                    bestAcc = a
                }
            }
            return best
        }

        private fun acc(a: Float) = if (a > 0) a else Float.MAX_VALUE   // unknown accuracy counts as the worst

        /** Moved far enough for the prepared clip to take the new position: more than 100 m and
         *  more than the fix's own uncertainty, so fixes wobbling around one place don't rebuild
         *  the clip every 10 s (#128). */
        fun movedEnough(distanceM: Float, accuracyM: Float) = ClipRecorder.movedFar(distanceM, accuracyM)   // one rule (#138)

        private fun ageMs(l: Location) = (SystemClock.elapsedRealtimeNanos() - l.elapsedRealtimeNanos) / 1_000_000L
    }
}
