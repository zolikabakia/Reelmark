package app.reelmark.camera

import java.util.Locale
import kotlin.math.sqrt

/** Track mode for VFX (1.1.0, #297): the phone's motion during a take, and the lens it was shot
 *  with, for matchmoving. The rules are plain Kotlin and unit-tested; MotionTrack records. */
object TrackRules {
    /** The poses file's header: clip time (s, from the first recorded frame, pauses left out), the
     *  video frame it falls in, the phone's orientation as a unit quaternion (w, x, y, z; Android's
     *  rotation vector: the device's frame relative to east-north-up), and the latest gyroscope
     *  reading (rad/s about the device's x, y, z). */
    const val HEADER = "t_s,frame,qw,qx,qy,qz,gx,gy,gz"

    /** The most samples a second recorded (the sensor is asked for every 5 ms). */
    const val RATE_HZ = 200

    /** Whether track mode records a take shot at [captureRate] for a clip of [fps] (0 = the same):
     *  only when clip time is real time; slow motion and timelapse stretch or squeeze it, so the
     *  poses wouldn't match the frames. */
    fun applies(captureRate: Double, fps: Int): Boolean = captureRate <= 0.0 || kotlin.math.abs(captureRate - fps) < 0.01

    /** The rotation vector's quaternion (w, x, y, z): its fourth value when the sensor gives one,
     *  else worked out so the quaternion has length 1. */
    fun quaternion(v: FloatArray): FloatArray {
        val x = v.getOrElse(0) { 0f }
        val y = v.getOrElse(1) { 0f }
        val z = v.getOrElse(2) { 0f }
        val w = if (v.size >= 4) v[3] else sqrt(maxOf(0f, 1f - x * x - y * y - z * z))
        return floatArrayOf(w, x, y, z)
    }

    /** The clip time (s) of a sensor sample at [sensorNs] (monotonic clock) for a clip whose first
     *  frame was stamped [firstFrameNs], with [pausedNs] paused so far; negative before the clip. */
    fun clipTime(sensorNs: Long, firstFrameNs: Long, pausedNs: Long): Double = (sensorNs - firstFrameNs - pausedNs) / 1e9

    /** The video frame a clip time falls in at [fps] frames a second ([fractional]: x1000/1001, at
     *  the whole-ns interval the pipeline stamps the frames with, so the two never drift apart). */
    fun frameAt(tS: Double, fps: Int, fractional: Boolean): Long {
        if (tS < 0 || fps <= 0) return -1
        val pace = TakeKind.fractionalPace(fps, fractional)
        val intervalNs = if (pace > 0) pace.toDouble() else 1e9 / fps
        return ((tS * 1e9 + 1000) / intervalNs).toLong()   // 1 µs of slack for the seconds' rounding
    }

    /** One poses row. */
    fun row(tS: Double, frame: Long, q: FloatArray, gyro: FloatArray): String =
            String.format(Locale.US, "%.6f,%d,%.6f,%.6f,%.6f,%.6f,%.5f,%.5f,%.5f", tS, frame, q[0], q[1], q[2], q[3],
                    gyro.getOrElse(0) { 0f }, gyro.getOrElse(1) { 0f }, gyro.getOrElse(2) { 0f })

    /** The lens as the clip saw it, for matchmoving (written as JSON), worked out in the sensor's own
     *  frame and then turned and mirrored as the clip is (1.1.1, #376, #378):
     *  - the active array ([activeW] x [activeH] pixels, the frame of the camera's calibration);
     *  - zoomed by [zoom]: the camera's output is the array's centred 1/zoom crop;
     *  - the stream ([streamW] x [streamH], in the sensor's orientation) is the largest centred part
     *    of that crop with the stream's shape (a 16:9 stream is a crop of a 4:3 array, not a squeeze);
     *  - the clip shows [shareW] x [shareH] of the stream along its own width and height (centred) at
     *    [clipW] x [clipH] pixels as it plays;
     *  - from the sensor frame to the clip: turned [turn1] degrees clockwise, mirrored if [mirror1],
     *    turned [turn2] more, mirrored if [mirror2] (the GPU pipeline: the camera's own turn by the
     *    sensor orientation and the front camera's mirror, then the take's turn and flip; a take
     *    straight from the camera: its orientation tag only).
     *  Focal lengths in pixels come from the camera's calibration ([calib] = fx, fy, cx, cy, s) where
     *  it gives one, else from the focal length and the pixel array's physical size ([sensorWmm] x
     *  [sensorHmm] over [pixelW] x [pixelH]). [distortion] = k1, k2, k3, p1, p2 in the sensor frame. */
    class Intrinsics(val focalMm: Float, val sensorWmm: Float, val sensorHmm: Float, val pixelW: Int, val pixelH: Int,
                     val activeW: Int, val activeH: Int, val zoom: Double, val streamW: Int, val streamH: Int,
                     val clipW: Int, val clipH: Int, val shareW: Double, val shareH: Double,
                     val turn1: Int, val mirror1: Boolean, val turn2: Int, val mirror2: Boolean,
                     val calib: FloatArray?, val distortion: FloatArray?,
                     val sensorOrientation: Int = 0, val front: Boolean = false) {
        /** The clockwise turn from the sensor's frame to the clip as it plays. */
        val rotation get() = (((turn1 + turn2) % 360) + 360) % 360
        /** The clip is mirrored against the scene. */
        val mirrored get() = mirror1 != mirror2
    }

    /** The clip's intrinsics: fx, fy, cx, cy (clip pixels, as it plays), the horizontal field of
     *  view (degrees), and the distortion's tangential terms p1, p2 turned with the clip. */
    fun derive(i: Intrinsics): DoubleArray {
        val quarter = i.rotation % 180 == 90
        // the zoomed crop of the active array, and the stream's centred part of it
        val z = if (i.zoom > 0) i.zoom else 1.0
        val cropW = i.activeW / z
        val cropH = i.activeH / z
        val sAspect = if (i.streamW > 0 && i.streamH > 0) i.streamW.toDouble() / i.streamH else cropW / cropH
        var rw = cropW
        var rh = cropW / sAspect
        if (rh > cropH) {
            rh = cropH
            rw = cropH * sAspect
        }
        // the clip's part of the stream, in the sensor's axes
        val shareX = if (quarter) i.shareH else i.shareW
        val shareY = if (quarter) i.shareW else i.shareH
        val regW = rw * shareX
        val regH = rh * shareY
        val ox = (i.activeW - regW) / 2
        val oy = (i.activeH - regH) / 2
        // the clip's pixels along the sensor's axes
        val pxX = (if (quarter) i.clipH else i.clipW).toDouble()
        val pxY = (if (quarter) i.clipW else i.clipH).toDouble()
        val kx = pxX / regW
        val ky = pxY / regH
        val c = i.calib?.takeIf { it.size >= 4 && it[0] > 0 && it[1] > 0 }
        val fxA = c?.get(0)?.toDouble() ?: (i.focalMm.toDouble() / i.sensorWmm * i.pixelW)
        val fyA = c?.get(1)?.toDouble() ?: (i.focalMm.toDouble() / i.sensorHmm * i.pixelH)
        val cxA = c?.get(2)?.toDouble() ?: (i.activeW / 2.0)
        val cyA = c?.get(3)?.toDouble() ?: (i.activeH / 2.0)
        val g = doubleArrayOf(fxA * kx, fyA * ky, (cxA - ox) * kx, (cyA - oy) * ky, pxX, pxY,
                i.distortion?.getOrNull(3)?.toDouble() ?: 0.0, i.distortion?.getOrNull(4)?.toDouble() ?: 0.0)
        turn(g, i.turn1)
        if (i.mirror1) mirror(g)
        turn(g, i.turn2)
        if (i.mirror2) mirror(g)
        val hfov = Math.toDegrees(2 * kotlin.math.atan(g[4] / (2 * g[0])))
        return doubleArrayOf(g[0], g[1], g[2], g[3], hfov, g[6], g[7])
    }

    /** [g] = fx, fy, cx, cy, width, height, p1, p2, turned [deg] clockwise (y down): a quarter
     *  turn maps (x, y) to (height - y, x), and the tangential terms (p1, p2) to (p2, -p1) (#378). */
    private fun turn(g: DoubleArray, deg: Int) {
        repeat((((deg % 360) + 360) % 360) / 90) {
            val (fx, fy, cx, cy) = g
            val w = g[4]
            val h = g[5]
            val p1 = g[6]
            g[0] = fy; g[1] = fx; g[2] = h - cy; g[3] = cx; g[4] = h; g[5] = w
            g[6] = g[7]; g[7] = -p1
        }
    }

    /** [g] mirrored left to right: x goes to width - x, and p2 changes sign. */
    private fun mirror(g: DoubleArray) {
        g[2] = g[4] - g[2]
        g[7] = -g[7]
    }

    /** The distortion as the clip sees it: k1, k2, k3 as given, p1, p2 turned with the clip. */
    private fun clipDistortion(i: Intrinsics, d: DoubleArray): DoubleArray? {
        val k = i.distortion ?: return null
        if (k.size < 5) return k.map { it.toDouble() }.toDoubleArray()
        return doubleArrayOf(k[0].toDouble(), k[1].toDouble(), k[2].toDouble(), d[5], d[6])
    }

    /** The intrinsics as JSON text (no library: a few numbers). Besides the clip's own intrinsics it
     *  gives what turns the phone's poses into the camera's (#381): the sensor orientation, the
     *  lens's facing, and the clip's turn and mirror from the sensor's frame. */
    fun json(i: Intrinsics, lens: String, fps: Int, fractional: Boolean): String {
        val d = derive(i)
        fun n(v: Double) = String.format(Locale.US, "%.4f", v)
        fun arr(a: FloatArray?) = a?.joinToString(",", "[", "]") { String.format(Locale.US, "%.6f", it) } ?: "null"
        fun darr(a: DoubleArray?) = a?.joinToString(",", "[", "]") { String.format(Locale.US, "%.6f", it) } ?: "null"
        return "{\n" +
                "  \"lens\": \"${lens.replace("\"", "'").replace("\\", "/")}\",\n" +
                "  \"clip_width\": ${i.clipW}, \"clip_height\": ${i.clipH},\n" +
                "  \"fps\": ${if (fractional) n(fps * 1000.0 / 1001.0) else fps.toString()},\n" +
                "  \"focal_length_mm\": ${n(i.focalMm.toDouble())},\n" +
                "  \"sensor_width_mm\": ${n(i.sensorWmm.toDouble())}, \"sensor_height_mm\": ${n(i.sensorHmm.toDouble())},\n" +
                "  \"zoom\": ${n(if (i.zoom > 0) i.zoom else 1.0)},\n" +
                "  \"stream_width\": ${i.streamW}, \"stream_height\": ${i.streamH},\n" +
                "  \"clip_share_of_stream\": [${n(i.shareW)}, ${n(i.shareH)}],\n" +
                "  \"fx_px\": ${n(d[0])}, \"fy_px\": ${n(d[1])}, \"cx_px\": ${n(d[2])}, \"cy_px\": ${n(d[3])},\n" +
                "  \"horizontal_fov_deg\": ${n(d[4])},\n" +
                "  \"sensor_orientation\": ${i.sensorOrientation},\n" +
                "  \"lens_facing\": \"${if (i.front) "front" else "back"}\",\n" +
                "  \"clip_rotation_deg\": ${i.rotation},\n" +
                "  \"clip_mirrored\": ${i.mirrored},\n" +
                "  \"camera_calibration\": ${arr(i.calib)},\n" +
                "  \"distortion\": ${darr(clipDistortion(i, doubleArrayOf(0.0, 0.0, 0.0, 0.0, 0.0, d[5], d[6])))},\n" +
                "  \"distortion_sensor\": ${arr(i.distortion)},\n" +
                "  \"distortion_model\": \"Android LENS_DISTORTION: k1, k2, k3, p1, p2 (Brown-Conrady); 'distortion' is turned with the clip, 'distortion_sensor' is the camera's own\",\n" +
                "  \"poses\": \"${HEADER}\"\n" +
                "}\n"
    }

    /** The clip's share of the stream for the lens file (1.1.2, #402): from the turn fixed at the
     *  press ([pressTurn], clockwise from the phone's natural picture), which the clip's crop
     *  follows for the whole take, never from how the phone is held at the stop. */
    fun pressShare(clipW: Int, clipH: Int, streamW: Int, streamH: Int, pressTurn: Int): Pair<Float, Float> =
            ClipShape.fieldOfView(clipW, clipH, streamW, streamH, (((pressTurn % 360) + 360) % 360) % 180 == 0)

    /** The take's clock for track mode (1.1.1, #375, #381): its zero and its pauses, in monotonic
     *  ns. Both kinds of take start it in the same place, so a take straight from the camera has its
     *  own zero, never 0 and never the last take's. */
    class TakeClock {
        @Volatile var startNs = 0L
            private set
        @Volatile var pausedTotalNs = 0L
            private set
        @Volatile private var pausedAtNs = -1L

        fun start(now: Long) {
            startNs = now
            pausedTotalNs = 0
            pausedAtNs = -1
        }

        fun pause(now: Long) {
            if (pausedAtNs < 0) pausedAtNs = now
        }

        fun resume(now: Long) {
            if (pausedAtNs >= 0) pausedTotalNs += now - pausedAtNs
            pausedAtNs = -1
        }

        /** The take's time zero: the first frame's stamp where the app sees the frames
         *  ([targetFirstNs], 0 before it), else for a take straight from the camera its start. */
        fun zero(targetFirstNs: Long, direct: Boolean): Long = when {
            targetFirstNs > 0 -> targetFirstNs
            direct -> startNs
            else -> 0L
        }
    }

    /** The stamps of the last frames that went into the clip (1.1.1, #381), so a pose takes the
     *  number of the frame really showing at its time, not one worked out from the frame rate.
     *  Written on the GL thread, read on the track thread. */
    class FrameRing(private val capacity: Int) {
        private val stamps = LongArray(capacity)
        private var count = 0L

        @Synchronized
        fun add(stampNs: Long) {
            stamps[(count % capacity).toInt()] = stampNs
            count++
        }

        /** The number of the frame showing at [ns]: the last one stamped at or before it; -1 when
         *  [ns] is before every frame still remembered (or none came yet). */
        @Synchronized
        fun frameAt(ns: Long): Long {
            var i = count - 1
            val oldest = maxOf(0L, count - capacity)
            while (i >= oldest) {
                if (stamps[(i % capacity).toInt()] <= ns) return i
                i--
            }
            return -1
        }
    }

    /** The track files' names (1.1.1, #379): one pair per take, named after the take as saved (the
     *  clip's own display name read back, so a clip Android renamed 'X (1)' has 'X (1)_track.csv'),
     *  and deleted only with the take's last part. */
    object Names {
        private val PART = Regex("^(.*)_p(\\d+)$")

        /** The take a clip file belongs to: its name without the extension and the '_pN' of a
         *  later part. */
        fun takeOf(displayName: String): String {
            val stem = displayName.substringBeforeLast('.', displayName)
            return PART.find(stem)?.groupValues?.get(1)?.takeIf { it.isNotEmpty() } ?: stem
        }

        fun csv(take: String) = take + "_track.csv"
        fun json(take: String) = take + "_lens.json"

        /** Whether [take]'s track goes now: no clip that stays ([remaining], display names, those
         *  being deleted left out) belongs to it. */
        fun deleteWith(take: String, remaining: Collection<String>): Boolean = remaining.none { takeOf(it) == take }
    }

    /** The poses file's writer (1.1.1, #377): a write that fails (storage full) ends the track,
     *  closed and marked [failed], and never reaches the thread as an exception. */
    class TrackWriter(private var w: java.io.Writer?) {
        @Volatile var failed = false
            private set
        @Volatile var failure: String? = null
            private set

        /** Writes one line; false once the track has failed or been closed. */
        fun line(s: String): Boolean {
            val o = w ?: return false
            return try {
                o.write(s)
                o.write("\n")
                true
            } catch (e: java.io.IOException) {
                failed = true
                failure = e.toString()
                close()
                false
            }
        }

        fun close() {
            val o = w ?: return
            w = null
            try { o.close() } catch (_: java.io.IOException) { }
        }
    }
}
