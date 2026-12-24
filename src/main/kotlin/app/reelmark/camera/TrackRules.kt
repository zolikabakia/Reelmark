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

    /** The lens as the clip saw it, for matchmoving (written as JSON): the focal length in mm and
     *  in the clip's pixels, the sensor's physical size, the principal point in the clip's pixels,
     *  and the lens's distortion as the camera gives it. The clip is the stream's [viewW] x [viewH]
     *  share (centred) scaled to [clipW] x [clipH]; the stream covers the sensor's active area. Where
     *  the camera gives its own calibration ([calib] = fx, fy, cx, cy, s in active-array pixels) the
     *  principal point and focal length come from it, else from the centre and the focal length. */
    class Intrinsics(val focalMm: Float, val sensorWmm: Float, val sensorHmm: Float, val activeW: Int, val activeH: Int,
                     val clipW: Int, val clipH: Int, val viewW: Double, val viewH: Double, val calib: FloatArray?, val distortion: FloatArray?)

    /** The derived numbers: fx, fy, cx, cy in the clip's pixels, and the horizontal field of view (degrees). */
    fun derive(i: Intrinsics): DoubleArray {
        // the clip's pixels per active-array pixel, and where the clip's crop starts in the array
        val cropW = i.activeW * i.viewW
        val cropH = i.activeH * i.viewH
        val sx = i.clipW / cropW
        val sy = i.clipH / cropH
        val x0 = (i.activeW - cropW) / 2
        val y0 = (i.activeH - cropH) / 2
        val c = i.calib
        val fxA = if (c != null && c.size >= 4 && c[0] > 0) c[0].toDouble() else i.focalMm.toDouble() / i.sensorWmm * i.activeW
        val fyA = if (c != null && c.size >= 4 && c[1] > 0) c[1].toDouble() else i.focalMm.toDouble() / i.sensorHmm * i.activeH
        val cxA = if (c != null && c.size >= 4 && c[2] > 0) c[2].toDouble() else i.activeW / 2.0
        val cyA = if (c != null && c.size >= 4 && c[3] > 0) c[3].toDouble() else i.activeH / 2.0
        val fx = fxA * sx
        val fy = fyA * sy
        val hfov = Math.toDegrees(2 * kotlin.math.atan(i.clipW / (2 * fx)))
        return doubleArrayOf(fx, fy, (cxA - x0) * sx, (cyA - y0) * sy, hfov)
    }

    /** The intrinsics as JSON text (no library: a few numbers). */
    fun json(i: Intrinsics, lens: String, fps: Int, fractional: Boolean): String {
        val d = derive(i)
        fun n(v: Double) = String.format(Locale.US, "%.4f", v)
        fun arr(a: FloatArray?) = a?.joinToString(",", "[", "]") { String.format(Locale.US, "%.6f", it) } ?: "null"
        return "{\n" +
                "  \"lens\": \"${lens.replace("\"", "'")}\",\n" +
                "  \"clip_width\": ${i.clipW}, \"clip_height\": ${i.clipH},\n" +
                "  \"fps\": ${if (fractional) n(fps * 1000.0 / 1001.0) else fps.toString()},\n" +
                "  \"focal_length_mm\": ${n(i.focalMm.toDouble())},\n" +
                "  \"sensor_width_mm\": ${n(i.sensorWmm.toDouble())}, \"sensor_height_mm\": ${n(i.sensorHmm.toDouble())},\n" +
                "  \"clip_share_of_sensor\": [${n(i.viewW)}, ${n(i.viewH)}],\n" +
                "  \"fx_px\": ${n(d[0])}, \"fy_px\": ${n(d[1])}, \"cx_px\": ${n(d[2])}, \"cy_px\": ${n(d[3])},\n" +
                "  \"horizontal_fov_deg\": ${n(d[4])},\n" +
                "  \"camera_calibration\": ${arr(i.calib)},\n" +
                "  \"distortion\": ${arr(i.distortion)},\n" +
                "  \"distortion_model\": \"Android LENS_DISTORTION: k1, k2, k3, p1, p2 (Brown-Conrady, in active-array pixels)\",\n" +
                "  \"poses\": \"${HEADER}\"\n" +
                "}\n"
    }
}
