package app.reelmark.camera

import android.graphics.ImageFormat
import android.hardware.camera2.CameraCharacteristics
import android.media.MediaRecorder
import android.os.Build
import java.util.Locale

/** Everything Camera2 says one lens can do, as plain values (read once per lens by [read]); the
 *  rules on top (what to offer, how to describe it) are pure and unit-tested. Mode lists are the
 *  Camera2 constants the lens lists; empty = the key isn't there. */
class LensCaps(
        val hardwareLevel: Int = -1,
        val capabilities: IntArray = IntArray(0),
        val videoSizes: List<IntArray> = emptyList(),
        val fpsRanges: List<IntArray> = emptyList(),
        /** Constrained high-speed configurations: {width, height, fps low, fps high}. */
        val highSpeed: List<IntArray> = emptyList(),
        val oisModes: IntArray = IntArray(0),
        val videoStabModes: IntArray = IntArray(0),
        val noiseModes: IntArray = IntArray(0),
        val edgeModes: IntArray = IntArray(0),
        val tonemapModes: IntArray = IntArray(0),
        val maxCurvePoints: Int = 0,
        val aberrationModes: IntArray = IntArray(0),
        val faceModes: IntArray = IntArray(0),
        val maxFaces: Int = 0,
        val flash: Boolean = false,
        val zoomRange: FloatArray? = null,
        val maxDigitalZoom: Float = 1f,
        val dynamicRange: LongArray = LongArray(0),
        /** The camera's recommended 10-bit dynamic range profile (API 34), 0 when not listed. */
        val recommended10Bit: Long = 0L,
        val rawSizes: List<IntArray> = emptyList(),
        val aeLock: Boolean = false,
        val awbLock: Boolean = false,
        val isoRange: IntArray? = null,
        val exposureRangeNs: LongArray? = null,
        val focalLengths: FloatArray = FloatArray(0),
        val apertures: FloatArray = FloatArray(0),
        val minFocusDioptres: Float = 0f,
        /** The colour matrices (CIE XYZ to the camera's RGB, row by row) and their reference lights' EXIF codes, for the
         *  live white balance estimate (1.4.0, #526); null when the camera lists none. */
        val colorMatrix1: DoubleArray? = null,
        val colorMatrix2: DoubleArray? = null,
        val illuminant1: Int = 21,
        val illuminant2: Int = 0,
) {
    /** RAW capture (DNG) is offered. */
    val raw get() = CAP_RAW in capabilities && rawSizes.isNotEmpty()

    /** The camera takes a tone curve of the app's own (RM Log in the camera, best quality). */
    val curve get() = TONEMAP_CONTRAST_CURVE in tonemapModes && maxCurvePoints >= 32

    /** HLG 10-bit output (DynamicRangeProfiles.HLG10). */
    val hlg10 get() = HLG10 in dynamicRange

    /** Frame rates of the high-speed (slow-motion) configurations, low to high. */
    fun highSpeedFps(): List<Int> = highSpeed.filter { it[2] == it[3] }.map { it[3] }.distinct().sorted()

    /** The settings choices for one kind of mode: "" (the camera's default) and each listed mode. */
    fun choices(kind: Kind): List<Pair<String, String>> {
        val modes = modesOf(kind)
        if (modes.isEmpty()) return emptyList()
        return listOf("" to "Camera default") + modes.sorted().map { it.toString() to modeName(kind, it) }
    }

    fun modesOf(kind: Kind): IntArray = when (kind) {
        Kind.OIS -> oisModes
        Kind.VIDEO_STAB -> videoStabModes
        Kind.NOISE -> noiseModes
        Kind.EDGE -> edgeModes
        Kind.TONEMAP -> tonemapModes.filter { it == 1 || it == 2 }.toIntArray()   // fast, high quality (curves are the colour pipeline's)
        Kind.ABERRATION -> aberrationModes
        Kind.FACES -> faceModes
    }

    enum class Kind { OIS, VIDEO_STAB, NOISE, EDGE, TONEMAP, ABERRATION, FACES }

    /** What the Camera info screen lists for this lens, label to value. */
    fun describe(): List<Pair<String, String>> {
        val out = ArrayList<Pair<String, String>>()
        out += "Hardware level" to levelName(hardwareLevel)
        out += "Capabilities" to capabilities.sorted().joinToString(", ") { capName(it) }.ifEmpty { "-" }
        out += "Recording sizes" to videoSizes.sortedByDescending { it[0].toLong() * it[1] }.joinToString(", ") { "${it[0]}x${it[1]}" }.ifEmpty { "-" }
        out += "Frame-rate ranges" to fpsRanges.joinToString(", ") { if (it[0] == it[1]) "${it[0]}" else "${it[0]}-${it[1]}" }.ifEmpty { "-" }
        out += "High speed (slow motion)" to highSpeed.joinToString(", ") { "${it[0]}x${it[1]} @ ${it[3]}" }.ifEmpty { "none" }
        out += "10-bit / HDR output" to dynamicRange.filter { it != 1L }.joinToString(", ") { rangeName(it) }.ifEmpty { "none" }
        out += "RAW" to if (raw) rawSizes.joinToString(", ") { "${it[0]}x${it[1]}" } else "none"
        isoRange?.let { out += "ISO" to "${it[0]}-${it[1]}" }
        exposureRangeNs?.let { out += "Shutter" to "${shutter(it[1])} to ${shutter(it[0])}" }
        if (focalLengths.isNotEmpty()) out += "Focal length" to focalLengths.joinToString(", ") { String.format(Locale.US, "%.2f mm", it) }
        if (apertures.isNotEmpty()) out += "Aperture" to apertures.joinToString(", ") { String.format(Locale.US, "f/%.1f", it) }
        out += "Focus" to if (minFocusDioptres > 0) String.format(Locale.US, "manual, closest %.0f cm", 100 / minFocusDioptres) else "fixed"
        out += "Zoom" to (zoomRange?.let { String.format(Locale.US, "%.1fx to %.1fx (zoom ratio)", it[0], it[1]) }
                ?: String.format(Locale.US, "up to %.1fx (crop)", maxDigitalZoom))
        for (k in Kind.entries) out += kindName(k) to modesOf(k).sorted().joinToString(", ") { modeName(k, it) }.ifEmpty { "none" }
        out += "Tone curve" to if (curve) "takes a curve of $maxCurvePoints points (RM Log in the camera)" else "no custom curve (RM Log made on the GPU)"
        out += "Torch" to if (flash) "yes" else "no"
        out += "Locks" to listOfNotNull(if (aeLock) "exposure" else null, if (awbLock) "white balance" else null).joinToString(", ").ifEmpty { "none" }
        return out
    }

    companion object {
        val EMPTY = LensCaps()

        const val CAP_MANUAL_SENSOR = 1
        const val CAP_RAW = 3
        const val CAP_HIGH_SPEED = 9
        const val TONEMAP_CONTRAST_CURVE = 0
        const val HLG10 = 2L

        private fun shutter(ns: Long) = if (ns >= 1_000_000_000L) String.format(Locale.US, "%.1f s", ns / 1e9)
        else "1/" + Math.round(1e9 / ns.coerceAtLeast(1))

        fun levelName(l: Int) = when (l) {
            0 -> "Limited"
            1 -> "Full"
            2 -> "Legacy"
            3 -> "Level 3"
            4 -> "External"
            else -> "unknown"
        }

        fun capName(c: Int) = when (c) {
            0 -> "backward compatible"
            1 -> "manual sensor"
            2 -> "manual post-processing"
            3 -> "RAW"
            4 -> "private reprocessing"
            5 -> "read sensor settings"
            6 -> "burst"
            7 -> "YUV reprocessing"
            8 -> "depth"
            9 -> "high-speed video"
            10 -> "motion tracking"
            11 -> "multi-lens camera"
            12 -> "monochrome"
            13 -> "secure image"
            14 -> "system camera"
            15 -> "offline processing"
            16 -> "ultra-high resolution"
            17 -> "remosaic reprocessing"
            18 -> "10-bit output"
            19 -> "stream use cases"
            20 -> "colour spaces"
            else -> "capability $c"
        }

        fun rangeName(p: Long) = when (p) {
            1L -> "standard"
            2L -> "HLG 10-bit"
            4L -> "HDR10"
            8L -> "HDR10+"
            16L, 32L, 64L, 128L, 256L, 512L, 1024L, 2048L -> "Dolby Vision ($p)"
            else -> "profile $p"
        }

        fun kindName(k: Kind) = when (k) {
            Kind.OIS -> "Optical stabilisation"
            Kind.VIDEO_STAB -> "Video stabilisation"
            Kind.NOISE -> "Noise reduction"
            Kind.EDGE -> "Sharpening"
            Kind.TONEMAP -> "Tone-curve quality"
            Kind.ABERRATION -> "Colour-fringe correction"
            Kind.FACES -> "Face detection"
        }

        fun modeName(k: Kind, m: Int): String = when (k) {
            Kind.OIS -> if (m == 1) "On" else "Off"
            Kind.VIDEO_STAB -> when (m) { 0 -> "Off"; 1 -> "On"; 2 -> "Preview stabilisation"; else -> "mode $m" }
            Kind.NOISE -> when (m) { 0 -> "Off"; 1 -> "Fast"; 2 -> "High quality"; 3 -> "Minimal"; 4 -> "Zero shutter lag"; else -> "mode $m" }
            Kind.EDGE -> when (m) { 0 -> "Off"; 1 -> "Fast"; 2 -> "High quality"; 3 -> "Zero shutter lag"; else -> "mode $m" }
            Kind.TONEMAP -> when (m) { 0 -> "Contrast curve"; 1 -> "Fast"; 2 -> "High quality"; 3 -> "Gamma"; 4 -> "Preset curve"; else -> "mode $m" }
            Kind.ABERRATION -> when (m) { 0 -> "Off"; 1 -> "Fast"; 2 -> "High quality"; else -> "mode $m" }
            Kind.FACES -> when (m) { 0 -> "Off"; 1 -> "Simple"; 2 -> "Full"; else -> "mode $m" }
        }

        /** One lens of a multi-lens camera: the session and every request go to the [logical]
         *  camera, so what a request can ask for (modes, curve, HLG, locks, torch, zoom, frame
         *  rates, recording and high-speed sizes) must be listed there, and mode lists, the curve
         *  and HLG by both; the optics (ISO, shutter, focal length, aperture, focus) and the RAW
         *  stream are the [physical] lens's own (#168). */
        fun combine(physical: LensCaps, logical: LensCaps): LensCaps {
            fun both(a: IntArray, b: IntArray) = a.filter { it in b }.toIntArray()
            return LensCaps(
                    hardwareLevel = logical.hardwareLevel,
                    // RAW is the lens's own: the engine takes it from the lens's stream (#195)
                    capabilities = (both(physical.capabilities, logical.capabilities).toList() +
                            listOfNotNull(CAP_RAW.takeIf { it in physical.capabilities })).distinct().toIntArray(),
                    videoSizes = logical.videoSizes,
                    fpsRanges = logical.fpsRanges,
                    highSpeed = logical.highSpeed,
                    oisModes = both(physical.oisModes, logical.oisModes),
                    videoStabModes = both(physical.videoStabModes, logical.videoStabModes),
                    noiseModes = both(physical.noiseModes, logical.noiseModes),
                    edgeModes = both(physical.edgeModes, logical.edgeModes),
                    tonemapModes = both(physical.tonemapModes, logical.tonemapModes),
                    maxCurvePoints = minOf(physical.maxCurvePoints, logical.maxCurvePoints),
                    aberrationModes = both(physical.aberrationModes, logical.aberrationModes),
                    faceModes = both(physical.faceModes, logical.faceModes),
                    maxFaces = minOf(physical.maxFaces, logical.maxFaces),
                    flash = logical.flash,
                    zoomRange = logical.zoomRange,
                    maxDigitalZoom = logical.maxDigitalZoom,
                    dynamicRange = physical.dynamicRange.filter { it in logical.dynamicRange }.toLongArray(),
                    recommended10Bit = logical.recommended10Bit,
                    rawSizes = physical.rawSizes,
                    aeLock = logical.aeLock,
                    awbLock = logical.awbLock,
                    isoRange = physical.isoRange,
                    exposureRangeNs = physical.exposureRangeNs,
                    focalLengths = physical.focalLengths,
                    apertures = physical.apertures,
                    minFocusDioptres = physical.minFocusDioptres,
                    colorMatrix1 = physical.colorMatrix1 ?: logical.colorMatrix1,
                    colorMatrix2 = if (physical.colorMatrix1 != null) physical.colorMatrix2 else logical.colorMatrix2,
                    illuminant1 = if (physical.colorMatrix1 != null) physical.illuminant1 else logical.illuminant1,
                    illuminant2 = if (physical.colorMatrix1 != null) physical.illuminant2 else logical.illuminant2,
            )
        }

        /** Reads a lens's capabilities; anything that can't be read is left out. */
        fun read(cc: CameraCharacteristics): LensCaps {
            fun <T> get(k: CameraCharacteristics.Key<T>): T? = try {
                cc.get(k)
            } catch (_: RuntimeException) {
                null
            }
            val map = get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            val video = try {
                map?.getOutputSizes(MediaRecorder::class.java)?.map { intArrayOf(it.width, it.height) }
            } catch (_: RuntimeException) {
                null
            }.orEmpty()
            val high = ArrayList<IntArray>()
            try {
                for (s in map?.highSpeedVideoSizes.orEmpty())
                    for (r in map?.getHighSpeedVideoFpsRangesFor(s).orEmpty())
                        high += intArrayOf(s.width, s.height, r.lower, r.upper)
            } catch (_: RuntimeException) {
                // none listed
            }
            val raw = try {
                map?.getOutputSizes(ImageFormat.RAW_SENSOR)?.map { intArrayOf(it.width, it.height) }
            } catch (_: RuntimeException) {
                null
            }.orEmpty()
            val ranges = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
                get(CameraCharacteristics.REQUEST_AVAILABLE_DYNAMIC_RANGE_PROFILES)?.supportedProfiles?.toLongArray() ?: LongArray(0)
            else LongArray(0)
            val recommended = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
                get(CameraCharacteristics.REQUEST_RECOMMENDED_TEN_BIT_DYNAMIC_RANGE_PROFILE) ?: 0L
            else 0L
            return LensCaps(
                    hardwareLevel = get(CameraCharacteristics.INFO_SUPPORTED_HARDWARE_LEVEL) ?: -1,
                    capabilities = get(CameraCharacteristics.REQUEST_AVAILABLE_CAPABILITIES) ?: IntArray(0),
                    videoSizes = video,
                    fpsRanges = get(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)?.map { intArrayOf(it.lower, it.upper) }.orEmpty(),
                    highSpeed = high,
                    oisModes = get(CameraCharacteristics.LENS_INFO_AVAILABLE_OPTICAL_STABILIZATION) ?: IntArray(0),
                    videoStabModes = get(CameraCharacteristics.CONTROL_AVAILABLE_VIDEO_STABILIZATION_MODES) ?: IntArray(0),
                    noiseModes = get(CameraCharacteristics.NOISE_REDUCTION_AVAILABLE_NOISE_REDUCTION_MODES) ?: IntArray(0),
                    edgeModes = get(CameraCharacteristics.EDGE_AVAILABLE_EDGE_MODES) ?: IntArray(0),
                    tonemapModes = get(CameraCharacteristics.TONEMAP_AVAILABLE_TONE_MAP_MODES) ?: IntArray(0),
                    maxCurvePoints = get(CameraCharacteristics.TONEMAP_MAX_CURVE_POINTS) ?: 0,
                    aberrationModes = get(CameraCharacteristics.COLOR_CORRECTION_AVAILABLE_ABERRATION_MODES) ?: IntArray(0),
                    faceModes = get(CameraCharacteristics.STATISTICS_INFO_AVAILABLE_FACE_DETECT_MODES) ?: IntArray(0),
                    maxFaces = get(CameraCharacteristics.STATISTICS_INFO_MAX_FACE_COUNT) ?: 0,
                    flash = get(CameraCharacteristics.FLASH_INFO_AVAILABLE) ?: false,
                    zoomRange = get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.let { floatArrayOf(it.lower, it.upper) },
                    maxDigitalZoom = get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f,
                    dynamicRange = ranges,
                    recommended10Bit = recommended,
                    rawSizes = raw,
                    aeLock = get(CameraCharacteristics.CONTROL_AE_LOCK_AVAILABLE) ?: false,
                    awbLock = get(CameraCharacteristics.CONTROL_AWB_LOCK_AVAILABLE) ?: false,
                    isoRange = get(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)?.let { intArrayOf(it.lower, it.upper) },
                    exposureRangeNs = get(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)?.let { longArrayOf(it.lower, it.upper) },
                    focalLengths = get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS) ?: FloatArray(0),
                    apertures = get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES) ?: FloatArray(0),
                    minFocusDioptres = get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f,
                    colorMatrix1 = matrix(get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1)),
                    colorMatrix2 = matrix(get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM2)),
                    illuminant1 = get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1) ?: 21,
                    illuminant2 = get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2)?.toInt() ?: 0,
            )
        }

        /** A colour transform as nine doubles, row by row. */
        private fun matrix(t: android.hardware.camera2.params.ColorSpaceTransform?): DoubleArray? = try {
            t?.let { m -> DoubleArray(9) { i -> m.getElement(i % 3, i / 3).toDouble() } }
        } catch (_: RuntimeException) {
            null
        }
    }
}
