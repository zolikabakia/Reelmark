package app.reelmark.camera

import android.content.ContentValues
import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCharacteristics
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import java.io.BufferedWriter
import java.io.File

/** Track mode for VFX (1.1.0, #297): while a take records, the phone's orientation (rotation
 *  vector) and turn rate (gyroscope) at up to 200 samples a second, each placed on the clip's own
 *  time from its first recorded frame (pauses left out) with the frame it falls in (TrackRules).
 *  Written to a temporary file as it comes; at the end saved beside the clip's name, with the
 *  lens's intrinsics, in Documents/Reelmark (Android keeps Movies for media files). */
class MotionTrack(private val context: Context, private val firstFrameNs: () -> Long, private val pausedMs: () -> Long,
                  private val paused: () -> Boolean, private val fps: Int, private val fractional: Boolean) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val thread = HandlerThread("rm-track").apply { start() }
    private val h = Handler(thread.looper)
    private val tmp = File(context.cacheDir, "track_${System.currentTimeMillis()}.csv")
    private var out: BufferedWriter? = null
    private val gyro = FloatArray(3)
    /** Monotonic minus the sensor clock (sensor events are stamped on the boot clock). */
    private val bootToMono = System.nanoTime() - SystemClock.elapsedRealtimeNanos()
    @Volatile var rows = 0
        private set
    var hasRotation = false
        private set

    fun start() {
        out = tmp.bufferedWriter().also { it.write(TrackRules.HEADER); it.newLine() }
        val period = 1_000_000 / TrackRules.RATE_HZ   // µs
        val rv = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR) ?: sm?.getDefaultSensor(Sensor.TYPE_GAME_ROTATION_VECTOR)
        hasRotation = rv != null
        rv?.let { sm?.registerListener(this, it, period, h) }
        sm?.getDefaultSensor(Sensor.TYPE_GYROSCOPE)?.let { sm.registerListener(this, it, period, h) }
        Log.i(TAG, "track mode: poses from ${rv?.name ?: "no rotation sensor"} at up to ${TrackRules.RATE_HZ} Hz (#297)")
    }

    override fun onSensorChanged(e: SensorEvent) {
        if (e.sensor.type == Sensor.TYPE_GYROSCOPE) {
            System.arraycopy(e.values, 0, gyro, 0, 3)
            return
        }
        val first = firstFrameNs()
        if (first <= 0 || paused()) return   // before the first frame, or paused: not in the clip
        val t = TrackRules.clipTime(e.timestamp + bootToMono, first, pausedMs() * 1_000_000L)
        if (t < 0) return
        val w = out ?: return
        w.write(TrackRules.row(t, TrackRules.frameAt(t, fps, fractional), TrackRules.quaternion(e.values), gyro))
        w.newLine()
        rows++
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit

    /** Stops and saves the poses and [lensJson] as "<clipName>_track.csv" and "_lens.json"; returns
     *  their entries (none saved for a take without a name). Runs on the caller's thread. */
    fun finish(clipName: String?, lensJson: String): List<Uri> {
        sm?.unregisterListener(this)
        val done = java.util.concurrent.CountDownLatch(1)
        h.post {
            try { out?.close() } catch (_: Exception) { }
            out = null
            done.countDown()
        }
        done.await(2, java.util.concurrent.TimeUnit.SECONDS)
        thread.quitSafely()
        val saved = ArrayList<Uri>()
        try {
            if (clipName.isNullOrEmpty()) return saved
            save(clipName + "_track.csv", "text/csv") { o -> tmp.inputStream().use { it.copyTo(o) } }?.let { saved += it }
            save(clipName + "_lens.json", "application/json") { o -> o.write(lensJson.toByteArray()) }?.let { saved += it }
            Log.i(TAG, "track mode: $rows poses and the lens saved for $clipName (#297)")
        } finally {
            tmp.delete()
        }
        return saved
    }

    private fun save(name: String, mime: String, write: (java.io.OutputStream) -> Unit): Uri? {
        val cr = context.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.Files.FileColumns.DISPLAY_NAME, name)
            put(MediaStore.Files.FileColumns.MIME_TYPE, mime)
            put(MediaStore.Files.FileColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER)
            put(MediaStore.Files.FileColumns.IS_PENDING, 1)
        }
        val uri = try {
            cr.insert(MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), cv)
        } catch (e: Exception) {
            Log.w(TAG, "track file $name not saved: $e")
            null
        } ?: return null
        return try {
            (cr.openOutputStream(uri) ?: error("can't open $name")).use(write)
            cr.update(uri, ContentValues().apply { put(MediaStore.Files.FileColumns.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Exception) {
            Log.w(TAG, "track file $name not saved: $e")
            try { cr.delete(uri, null, null) } catch (_: Exception) { }
            null
        }
    }

    companion object {
        private const val TAG = "Reelmark"
        const val FOLDER = "Reelmark"

        /** The lens's intrinsics for a clip of [clipW] x [clipH] showing [viewW] x [viewH] of the
         *  picture ([vertical]: the clip is the sensor's picture turned a quarter). */
        fun intrinsics(cc: CameraCharacteristics?, focalMm: Float, clipW: Int, clipH: Int, viewW: Double, viewH: Double,
                       vertical: Boolean): TrackRules.Intrinsics {
            val size = cc?.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val act = cc?.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)
            val calib = cc?.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION)
            val dist = cc?.get(CameraCharacteristics.LENS_DISTORTION)
            var sw = size?.width ?: 6.4f
            var sh = size?.height ?: 4.8f
            var aw = act?.width() ?: 4000
            var ah = act?.height() ?: 3000
            var c = calib?.takeIf { it.size >= 4 && it[0] > 0 }
            if (vertical) {
                // the clip is the picture turned a quarter: width and height swap
                sw = sh.also { sh = sw }
                aw = ah.also { ah = aw }
                c = c?.let { floatArrayOf(it[1], it[0], it[3], it[2], it.getOrElse(4) { 0f }) }
            }
            return TrackRules.Intrinsics(focalMm, sw, sh, aw, ah, clipW, clipH, viewW, viewH, c, dist)
        }
    }
}
