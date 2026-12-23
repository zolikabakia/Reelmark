package app.reelmark.camera

import android.content.Context
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CameraMetadata
import android.media.MediaRecorder
import android.os.Build
import android.util.Log
import android.util.Size
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Every lens the phone offers, each with its own limits.
 *
 *  A plain camera is one lens. A logical multi-camera (several physical lenses behind one camera
 *  id) is listed as its physical lenses, each opened through the engine's physical-camera
 *  support, so each lens shows its own focal length, aperture, ISO range and shutter range, and
 *  the pickers clamp to that lens.
 */
class LensCatalog(context: Context) {
    class Lens {
        var cameraIndex = 0              // index into CameraManager.getCameraIdList() (engine's camera id)
        var cameraId = ""                // CameraManager id string
        var physicalId: String? = null   // null for a plain camera
        var front = false
        var focalMm = 0f                 // real focal length
        var equivMm = 0                  // 35 mm equivalent (horizontal-diagonal crop factor)
        var apertures: FloatArray? = null   // f-numbers the lens offers
        var isoMin = 0
        var isoMax = 0
        var expMin = 0L                  // ns
        var expMax = 0L
        var minFocusDist = 0f            // dioptres, 0 = fixed focus
        var sensorOrientation = 0        // degrees, as the camera reports
        var streamW = 1280               // camera stream size for the recording pipeline
        var streamH = 960
        var distortionCorrection = false // offers lens-distortion correction
        var role = ""                    // "UW", "W", "T" or "" for a lone lens
        var ordinal = 0                  // 1-based within its facing
        internal var fpsRanges: Array<IntArray>? = null   // the camera's auto-exposure frame-rate ranges [lo, hi]
        internal val streamSizes = ArrayList<Size>()      // every size the camera can stream
        internal val streamMinFrameNs = ArrayList<Long>() // per size: its shortest frame time (0 = unknown)
        internal var legacy = false      // LEGACY hardware: the pipeline stays within 1080p (#103)
        internal var sensorAspect = 4 / 3.0   // the active sensor area's shape
        internal var recordMax: IntArray? = null   // the largest recording size the camera offers (#133)
        internal var chars: CameraCharacteristics? = null
        /** The logical camera's, for a lens of a multi-lens camera: requests go to it (#168). */
        internal var logicalChars: CameraCharacteristics? = null

        @Volatile private var capsRead: LensCaps? = null

        /** Everything else Camera2 lists for this lens (modes, high speed, HDR, RAW ...), read on
         *  first use (a background thread warms it after start, so the start never waits). For a
         *  lens of a multi-lens camera, what requests can ask for comes from the logical camera
         *  as well as the lens (#168). */
        val caps: LensCaps
            get() = capsRead ?: synchronized(this) {
                capsRead ?: readCaps().also { capsRead = it }
            }

        /** [caps] if already read, else null: never reads or waits (for onCreate, #181). */
        fun capsOrNull(): LensCaps? = capsRead

        /** HLG10 output, from that one key (lens and, for a lens of a multi-lens camera, the
         *  logical camera too, as [LensCaps.combine]): cheap enough for onCreate and a lens
         *  switch, where [caps] must not be read (#194). */
        val hlg10: Boolean by lazy {
            capsRead?.hlg10 ?: (listsHlg10(chars) && (physicalId == null || logicalChars == null || listsHlg10(logicalChars)))
        }

        /** Face detection, from that one key, the same way (#194). */
        val faceDetection: Boolean by lazy {
            capsRead?.let { c -> c.faceModes.any { it > 0 } } ?: run {
                val own = faceModes(chars)
                val logical = if (physicalId != null && logicalChars != null) faceModes(logicalChars) else own
                own.any { it > 0 && it in logical }
            }
        }

        private fun readCaps(): LensCaps {
            val own = chars?.let { LensCaps.read(it) } ?: return LensCaps.EMPTY
            val logical = logicalChars?.takeIf { physicalId != null } ?: return own
            return LensCaps.combine(own, LensCaps.read(logical))
        }

        private fun sizes() = Array(streamSizes.size) { intArrayOf(streamSizes[it].width, streamSizes[it].height) }

        /** Use the largest stream of this shape (width / height) that a clip with long side
         *  [needLong] at [fps] calls for (#113, #133); false if there is none. */
        fun matchStream(aspect: Double, needLong: Int = 0, fps: Int = 0): Boolean {
            val wh = sizes()
            val max = streamLimitFor(legacy, needLong, recordMax)
            val best = wh.indices.filter { i ->
                wh[i][0] <= max[0] && wh[i][1] <= max[1] && fastEnough(streamMinFrameNs.getOrElse(i) { 0L }, fps)
                        && abs(wh[i][0] / wh[i][1].toDouble() - aspect) < 0.02
            }.maxByOrNull { wh[it][0].toLong() * wh[it][1] } ?: return false
            streamW = wh[best][0]
            streamH = wh[best][1]
            return true
        }

        /** The sensor-shaped stream for a clip with long side [needLong] at [fps]: within what
         *  the camera guarantees (its recording size box) and fast enough (#113, #133). */
        fun chooseFor(needLong: Int, fps: Int = 0) {
            val wh = sizes()
            val pick = pickStream(wh, sensorAspect, streamLimitFor(legacy, needLong, recordMax), streamMinFrameNs.toLongArray(), fps)
            if (pick >= 0) {
                streamW = wh[pick][0]
                streamH = wh[pick][1]
            }
        }

        /** Frame rates from [candidates] this lens can run (#39). */
        fun fpsChoices(candidates: IntArray): List<Int> = fpsChoices(fpsRanges, candidates)

        /** [fps] if this lens can run it, else the closest lower rate it can (else its lowest). */
        fun closestFps(fps: Int): Int = closestFps(fpsChoices(FPS_CANDIDATES), fps)

        /** Short chip label, e.g. "B" or "F2". */
        fun shortLabel() = (if (front) "F" else "B") + (if (ordinal > 0) ordinal.toString() else "")

        fun describe() = (if (front) "Front " else "Back ") + (if (role.isEmpty()) "" else "$role ") + equivMm + "mm"

        fun hasIris() = (apertures?.size ?: 0) > 1

        fun sameAs(index: Int, physical: String?): Boolean =
                cameraIndex == index && physical.takeUnless { it.isNullOrEmpty() } == physicalId

        override fun toString() = describe() + " (" + cameraId + (physicalId?.let { "/$it" } ?: "") + ") f" + focalMm +
                " ISO " + isoMin + "-" + isoMax + " exp " + expMin + "-" + expMax + "ns"
    }

    private val lenses = ArrayList<Lens>()

    init {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val emulator = isEmulator()
        val ids: Array<String> = try {
            cm.cameraIdList
        } catch (e: Throwable) {
            Log.e(TAG, "failed to list cameras", e)
            emptyArray()
        }
        // each camera on its own: one that fails to answer doesn't hide the others (#53)
        val physicalOf = HashMap<String, Set<String>>()
        val unreadable = ArrayList<String>()
        val listed = listable(ids, object : Source<CameraCharacteristics> {
            override fun read(id: String) = cm.getCameraCharacteristics(id)
            override fun physicalIds(c: CameraCharacteristics): Set<String> = c.physicalCameraIds
        }, physicalOf, unreadable)
        for (id in unreadable)
            Log.e(TAG, "camera $id can't be read")
        for ((i, id) in ids.withIndex()) {
            val cc = listed[id] ?: continue   // unreadable, or already listed as a lens of a multi-lens camera
            // the camera's own details, inside a try like everything else read per camera (#144)
            val front: Boolean
            val fps: Array<IntArray>?
            val logicalCorrection: IntArray?
            try {
                front = cc.get(CameraCharacteristics.LENS_FACING) == CameraMetadata.LENS_FACING_FRONT
                fps = fpsRanges(cc)
                logicalCorrection = cc.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES)
            } catch (e: Throwable) {
                Log.e(TAG, "camera $id can't be read", e)
                continue
            }
            val phys = physicalOf[id]
            // a multi-lens camera is listed as its lenses; a plain camera as itself. One lens or
            // camera that can't be read hides nothing else (#127)
            val parts: List<String?> = if (phys != null && phys.size > 1) phys.toList() else listOf(null)
            for (p in parts) {
                try {
                    val pc = if (p != null) cm.getCameraCharacteristics(p) else cc
                    lenses += read(pc, emulator).apply {
                        cameraIndex = i
                        cameraId = id
                        physicalId = p
                        this.front = front
                        if (p != null) logicalChars = cc   // request-side capabilities (#168)
                        fpsRanges = fps   // the session runs at the logical camera's rates
                        // the correction key is set on the logical request: both must offer it (#48)
                        distortionCorrection = offersCorrection(
                                if (p != null) pc.get(CameraCharacteristics.DISTORTION_CORRECTION_AVAILABLE_MODES) else logicalCorrection,
                                logicalCorrection)
                    }
                } catch (e: Throwable) {
                    Log.e(TAG, "lens $id/${p ?: ""} can't be read", e)
                }
            }
        }
        // back lenses first, then front; each side from widest to longest
        lenses.sortWith(compareBy<Lens> { it.front }.thenBy { it.equivMm })
        assignRoles(false)
        assignRoles(true)
    }

    private fun assignRoles(front: Boolean) {
        val side = lenses.filter { it.front == front }
        for ((i, l) in side.withIndex()) {
            l.ordinal = if (side.size > 1) i + 1 else 0
            if (side.size > 1)
                l.role = when {
                    l.equivMm < 20 -> "UW"
                    l.equivMm > 45 -> "T"
                    else -> "W"
                }
        }
    }

    fun all(): List<Lens> = lenses

    fun find(cameraIndex: Int, physicalId: String?): Lens? = findIn(lenses, cameraIndex, physicalId)

    /** The lens a fresh install opens on: the main back lens (#240), not the widest. */
    fun firstBack(): Lens? = mainBack(lenses)

    /** Reads one camera's details (the camera service, or a fake in tests). */
    interface Source<T> {
        fun read(id: String): T?
        fun physicalIds(c: T): Set<String>?
    }

    companion object {
        /** The 35 mm-equivalent focal length a main camera has (24-28 mm on most phones). */
        const val MAIN_MM = 26

        /** The lens stored as [cameraIndex] / [physicalId]: that exact lens; else, when it can't be
         *  found (renamed or unreadable after an update, or a logical camera saved without a
         *  physical lens), the main lens of that camera, then the phone's main back lens, never the
         *  widest (#254). Pure; unit-tested. */
        fun findIn(lenses: List<Lens>, cameraIndex: Int, physicalId: String?): Lens? =
                lenses.firstOrNull { it.sameAs(cameraIndex, physicalId) }
                        ?: mainBack(lenses.filter { it.cameraIndex == cameraIndex })
                        ?: mainBack(lenses)

        /** The lens a start opens (#240, #251, #254): the stored one, or with none stored (a fresh
         *  install) the main back lens. */
        fun toOpen(lenses: List<Lens>, storedIndex: Int, storedPhysical: String?): Lens? =
                if (storedIndex < 0) mainBack(lenses) else findIn(lenses, storedIndex, storedPhysical)

        /** The main back lens (#240): the back lens in the W role nearest [MAIN_MM], else the
         *  back lens nearest it (a lone lens, or roles not set); a phone with no back lens opens
         *  its first. Back lenses are listed widest first, so the first one is often the
         *  ultra-wide, which must not be the default. Pure; unit-tested. */
        fun mainBack(lenses: List<Lens>): Lens? {
            // (no back lens among them, e.g. a front camera's lenses: its main one the same way)
            val back = lenses.filter { !it.front }.ifEmpty { lenses }
            val pool = back.filter { it.role == "W" }.ifEmpty { back }
            return pool.minWithOrNull(compareBy<Lens> { kotlin.math.abs(it.equivMm - MAIN_MM) }.thenBy { it.equivMm })
                    ?: lenses.firstOrNull()
        }

        private const val TAG = "LensCatalog"

        /** The frame rates Reelmark offers, where a lens can run them. High-speed rates (120/240)
         *  are not offered until the pipeline can ride a constrained high-speed session (#162). */
        val FPS_CANDIDATES = intArrayOf(24, 25, 30, 48, 50, 60)

        /** The rates the frame-rate ruler offers: candidates inside the lens's ranges that
         *  [engineOk] (the engine has a video profile); never empty. The same list the clamp
         *  ([closestFps]) and the fallback ([fallbackFps]) work from, so nothing offered is
         *  removed by them (#162). */
        fun offeredFps(ranges: Array<IntArray>?, engineOk: (Int) -> Boolean): List<Int> =
                fpsChoices(ranges, FPS_CANDIDATES).filter(engineOk).ifEmpty { listOf(30) }

        /** The rate to fall back to when [failed] can't carry the recording pipeline: the lens's
         *  highest rate below it (not a fixed 30), else its lowest; [failed] itself if there is
         *  nothing lower (#162). */
        fun fallbackFps(lensRates: List<Int>, failed: Int): Int =
                lensRates.filter { it < failed }.maxOrNull() ?: lensRates.minOrNull()?.takeIf { it < failed } ?: failed

        /** The emulator's camera layer refuses values outside these, whatever a lens reports. */
        const val EMU_ISO_MIN = 100
        const val EMU_ISO_MAX = 1600
        const val EMU_EXP_MIN = 1_000L
        const val EMU_EXP_MAX = 300_000_000L

        internal fun read(cc: CameraCharacteristics, emulator: Boolean): Lens {
            val l = Lens()
            l.focalMm = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)?.firstOrNull() ?: 4f
            l.equivMm = equivalent(cc, l.focalMm)
            l.apertures = cc.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)
            val iso = cc.get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            val exp = cc.get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            l.isoMin = iso?.lower ?: 100
            l.isoMax = iso?.upper ?: 800
            l.expMin = exp?.lower ?: 100_000L
            l.expMax = exp?.upper ?: 100_000_000L
            if (emulator) {
                l.isoMin = l.isoMin.coerceIn(EMU_ISO_MIN, EMU_ISO_MAX)
                l.isoMax = l.isoMax.coerceIn(EMU_ISO_MIN, EMU_ISO_MAX)
                l.expMin = l.expMin.coerceIn(EMU_EXP_MIN, EMU_EXP_MAX)
                l.expMax = l.expMax.coerceIn(EMU_EXP_MIN, EMU_EXP_MAX)
            }
            l.minFocusDist = cc.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            l.sensorOrientation = cc.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
            l.chars = cc
            chooseStream(cc, l)
            return l
        }

        // ---- pure helpers (unit-tested) ----

        /** The cameras to list, in id order: each read on its own, so one that fails to answer
         *  hides nothing else (#53), and without those already listed as a lens of a multi-lens
         *  camera. [physicalOf] is filled with each readable camera's lens ids, [failed] with
         *  the ids that couldn't be read (logged by the caller: no Android calls here). */
        fun <T : Any> listable(ids: Array<String>, src: Source<T>, physicalOf: MutableMap<String, Set<String>>,
                               failed: MutableList<String>): Map<String, T> {
            val read = LinkedHashMap<String, T>()
            for (id in ids) {
                try {
                    val c = src.read(id) ?: continue
                    read[id] = c
                    src.physicalIds(c)?.let { physicalOf[id] = it }
                } catch (e: Throwable) {
                    failed += id
                }
            }
            read.keys.removeAll(hiddenIds(ids.asList(), physicalOf))
            return read
        }

        /** Camera ids not to list on their own: those that are lenses of another listed
         *  multi-lens camera (some phones list them both ways, which would show each lens
         *  twice, #53). */
        fun hiddenIds(ids: List<String>, physicalOf: Map<String, Set<String>>): Set<String> =
                ids.flatMap { id -> physicalOf[id]?.takeIf { it.size > 1 }?.filter { it != id } ?: emptyList() }.toSet()

        /** Lens correction usable: the lens offers a correcting mode, and so does the camera the
         *  request is sent to (the logical camera for a lens of a multi-lens camera) (#48). */
        fun offersCorrection(lensModes: IntArray?, requestModes: IntArray?) =
                hasCorrecting(lensModes) && hasCorrecting(requestModes)

        private fun hasCorrecting(modes: IntArray?) = modes?.any {
            it == CameraMetadata.DISTORTION_CORRECTION_MODE_FAST || it == CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY
        } == true

        /** The correction mode to request on the live (preview and recording) request: FAST,
         *  since high quality may lower the frame rate (#47); OFF when switched off; -1 = leave
         *  unset. */
        fun correctionMode(offered: Boolean, on: Boolean) = when {
            !offered -> -1
            on -> CameraMetadata.DISTORTION_CORRECTION_MODE_FAST
            else -> CameraMetadata.DISTORTION_CORRECTION_MODE_OFF
        }

        /** The requested correction mode in words, for the log (#231): what a phone run reads to
         *  see whether lens correction was asked for. */
        fun correctionName(mode: Int) = when (mode) {
            -1 -> "not offered by this lens (left unset)"
            CameraMetadata.DISTORTION_CORRECTION_MODE_OFF -> "off"
            CameraMetadata.DISTORTION_CORRECTION_MODE_FAST -> "fast"
            CameraMetadata.DISTORTION_CORRECTION_MODE_HIGH_QUALITY -> "high quality"
            else -> "mode $mode"
        }

        private fun listsHlg10(cc: CameraCharacteristics?): Boolean =
                cc != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && try {
                    cc.get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.supportedProfiles?.contains(LensCaps.HLG10) == true
                } catch (_: RuntimeException) {
                    false
                }

        private fun faceModes(cc: CameraCharacteristics?): IntArray = try {
            cc?.get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES) ?: IntArray(0)
        } catch (_: RuntimeException) {
            IntArray(0)
        }

        internal fun fpsRanges(cc: CameraCharacteristics): Array<IntArray>? =
                cc.get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)
                        ?.map { intArrayOf(it.lower, it.upper) }?.toTypedArray()

        /** Candidates inside at least one of the camera's frame-rate ranges; with no ranges
         *  known, the common rates up to 30. */
        fun fpsChoices(ranges: Array<IntArray>?, candidates: IntArray): List<Int> =
                candidates.filter { f -> if (ranges.isNullOrEmpty()) f <= 30 else ranges.any { it[0] <= f && f <= it[1] } }

        fun closestFps(choices: List<Int>, fps: Int): Int = when {
            choices.isEmpty() -> 30
            fps in choices -> fps
            else -> choices.filter { it <= fps }.maxOrNull()?.takeIf { it > 0 } ?: choices[0]
        }

        /** The pipeline's camera stream: the sensor's own shape, every size the camera can
         *  stream with how fast it runs, and the largest recording size (#113, #133). */
        private fun chooseStream(cc: CameraCharacteristics, l: Lens) {
            val map = cc.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP) ?: return
            val active = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            val sizes = map.getOutputSizes(SurfaceTexture::class.java)
            if (sizes.isNullOrEmpty())
                return
            l.legacy = cc.get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL) == CameraMetadata.INFO_SUPPORTED_HARDWARE_LEVEL_LEGACY
            l.sensorAspect = if (active != null && active.height() > 0) active.width() / active.height().toDouble() else 4 / 3.0
            for (s in sizes) {
                l.streamSizes += s
                l.streamMinFrameNs += try {
                    map.getOutputMinFrameDuration(SurfaceTexture::class.java, s)
                } catch (_: RuntimeException) {
                    0L   // unknown: not used to rule the size out
                }
            }
            // the largest recording size: above LEGACY, a private stream up to it beside the
            // preview is what the camera guarantees (#133)
            l.recordMax = map.getOutputSizes(MediaRecorder::class.java)?.maxByOrNull { it.width.toLong() * it.height }
                    ?.let { intArrayOf(it.width, it.height) }
            l.chooseFor(0)
        }

        /** Largest pipeline stream, {width, height}, for clips up to 1080p. LEGACY cameras only
         *  promise a second private stream at preview size (at most 1080p), so a bigger one may
         *  not configure there (#103). */
        fun streamLimit(legacy: Boolean) = streamLimitFor(legacy, 0)

        /** Largest pipeline stream for a clip whose long side is [needLong] pixels (#113): at
         *  least 1920 wide (1440 high) as before, and as large as the clip needs, so a 4K clip
         *  gets real 4K detail. Above the 1080p-class default it stays within the camera's
         *  largest recording size [recordMax] (width and height), because a private stream up
         *  to that size beside the preview is what LIMITED and better cameras guarantee; a
         *  3840x2880 stream is not (#133). LEGACY stays within 1080p. */
        fun streamLimitFor(legacy: Boolean, needLong: Int, recordMax: IntArray? = null): IntArray {
            if (legacy)
                return intArrayOf(1920, 1080)
            var w = maxOf(1920, needLong)
            var h = maxOf(1440, needLong)
            if (needLong > 1920 && recordMax != null) {
                w = maxOf(1920, minOf(w, recordMax[0]))
                h = maxOf(1440, minOf(h, recordMax[1]))
            }
            return intArrayOf(w, h)
        }

        /** Whether a stream whose shortest frame time is [minFrameNs] (0 = unknown) can run at
         *  [fps] (0 = no rate given) (#133). */
        fun fastEnough(minFrameNs: Long, fps: Int) = fps <= 0 || minFrameNs <= 0 || minFrameNs <= 1_000_000_000L / fps

        /** Index of the largest size within [max] with the sensor's shape [want], else the
         *  largest within [max]; -1 if none fits. With [minFrameNs] and [fps], only sizes fast
         *  enough count (#133). */
        fun pickStream(sizes: Array<IntArray>, want: Double, max: IntArray, minFrameNs: LongArray? = null, fps: Int = 0): Int {
            val fits = sizes.indices.filter { i ->
                val (w, h) = sizes[i]
                w <= max[0] && h <= max[1] && h > 0 && fastEnough(minFrameNs?.getOrNull(i) ?: 0L, fps)
            }
            val area = { i: Int -> sizes[i][0].toLong() * sizes[i][1] }
            return fits.filter { abs(sizes[it][0] / sizes[it][1].toDouble() - want) < 0.03 }.maxByOrNull(area)
                    ?: fits.maxByOrNull(area) ?: -1
        }

        /** The part of an upright stream [uw] x [uh] a clip of [cw] x [ch] is cut from (its
         *  shape, as large as fits), {width, height} (#113). */
        fun cropFor(uw: Int, uh: Int, cw: Int, ch: Int): IntArray {
            val ca = cw / ch.toDouble()
            return if (uw / uh.toDouble() > ca) intArrayOf((uh * ca).roundToInt(), uh)
            else intArrayOf(uw, (uw / ca).roundToInt())
        }

        /** Whether that part has at least the clip's own pixels (2 % slack for rounding). */
        fun fills(uw: Int, uh: Int, cw: Int, ch: Int) = cropFor(uw, uh, cw, ch)[0] >= cw * 0.98

        /** 35 mm equivalent focal length from the sensor's active-area diagonal. */
        private fun equivalent(cc: CameraCharacteristics, focal: Float): Int {
            val phys = cc.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            if (phys == null || phys.width <= 0)
                return (focal * 7f).roundToInt()
            val px = cc.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val active = cc.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            var w = phys.width
            var h = phys.height
            if (px != null && active != null && px.width > 0 && px.height > 0) {
                w *= active.width() / px.width.toFloat()
                h *= active.height() / px.height.toFloat()
            }
            return (focal * 43.267 / sqrt((w * w + h * h).toDouble())).roundToInt()
        }

        fun isEmulator(): Boolean {
            val hw = Build.HARDWARE ?: ""
            return "ranchu" in hw || "goldfish" in hw || Build.PRODUCT.startsWith("sdk_")
        }
    }
}
