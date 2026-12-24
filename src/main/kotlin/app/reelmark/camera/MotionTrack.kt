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
import java.io.File

/** Track mode for VFX (1.1.0, #297): while a take records, the phone's orientation (rotation
 *  vector) and turn rate (gyroscope) at up to 200 samples a second, each placed on the clip's own
 *  time from its first recorded frame (pauses left out) with the frame it falls in (TrackRules).
 *  Written to a temporary file as it comes; at the end saved beside the clip's name, with the
 *  lens's intrinsics, in Documents/Reelmark (Android keeps Movies for media files). */
class MotionTrack(private val context: Context, private val firstFrameNs: () -> Long, private val pausedNs: () -> Long,
                  private val paused: () -> Boolean, private val fps: Int, private val fractional: Boolean,
                  /** The number of the frame in the clip at a monotonic time, from the frames' own stamps
                   *  (-1 where the app doesn't see the frames: then from the frame rate) (#381). */
                  private val frameOf: (Long) -> Long = { -1L }) : SensorEventListener {
    private val sm = context.getSystemService(SensorManager::class.java)
    private val thread = HandlerThread("rm-track").apply { start() }
    private val h = Handler(thread.looper)
    private val tmp = File(context.cacheDir, "track_${System.currentTimeMillis()}.csv")
    private var out: TrackRules.TrackWriter? = null
    private val gyro = FloatArray(3)
    /** Monotonic minus the sensor clock (sensor events are stamped on the boot clock). */
    private val bootToMono = System.nanoTime() - SystemClock.elapsedRealtimeNanos()
    @Volatile var rows = 0
        private set
    var hasRotation = false
        private set

    /** The track stopped early: a write failed (storage full), the take goes on (#377). */
    val failed get() = out?.failed == true || writeFailed
    @Volatile private var writeFailed = false

    fun start() {
        out = try {
            TrackRules.TrackWriter(tmp.bufferedWriter()).also { it.line(TrackRules.HEADER) }
        } catch (e: java.io.IOException) {
            Log.w(TAG, "track mode: can't write the poses ($e); the take records without them (#377)")
            writeFailed = true
            null
        }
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
        val mono = e.timestamp + bootToMono
        val t = TrackRules.clipTime(mono, first, pausedNs())
        if (t < 0) return
        val w = out ?: return
        // the frame really showing then, where the pipeline has the stamps; else from the rate
        val f = frameOf(mono).takeIf { it >= 0 } ?: TrackRules.frameAt(t, fps, fractional)
        if (w.line(TrackRules.row(t, f, TrackRules.quaternion(e.values), gyro))) rows++
        else if (w.failed && !writeFailed) {
            writeFailed = true
            sm?.unregisterListener(this)
            Log.w(TAG, "track mode stopped after $rows poses: ${w.failure}; the take goes on (#377)")
        }
    }

    override fun onAccuracyChanged(s: Sensor?, accuracy: Int) = Unit

    /** Stops and saves the poses and [lensJson] as "<clipName>_track.csv" and "_lens.json"; returns
     *  their entries (none saved for a take without a name). Runs on the caller's thread. */
    fun finish(clipName: String?, lensJson: String, clipUri: Uri? = null): List<Uri> {
        sm?.unregisterListener(this)
        val done = java.util.concurrent.CountDownLatch(1)
        h.post {
            out?.close()
            out = null
            done.countDown()
        }
        done.await(2, java.util.concurrent.TimeUnit.SECONDS)
        thread.quitSafely()
        val saved = ArrayList<Uri>()
        try {
            if (clipName.isNullOrEmpty()) return saved
            // named after the take as saved: Android may have renamed the clip (#379)
            val take = clipUri?.let { displayName(it) }?.let { TrackRules.Names.takeOf(it) } ?: clipName
            save(TrackRules.Names.csv(take), "text/csv") { o -> tmp.inputStream().use { it.copyTo(o) } }?.let { saved += it }
            save(TrackRules.Names.json(take), "application/json") { o -> o.write(lensJson.toByteArray()) }?.let { saved += it }
            Log.i(TAG, "track mode: $rows poses and the lens saved for $take (#297)")
        } finally {
            tmp.delete()
        }
        return saved
    }

    private fun displayName(uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    }

    private fun save(name: String, mime: String, write: (java.io.OutputStream) -> Unit): Uri? {
        val cr = context.contentResolver
        // a file of this name left behind by a deleted take would make Android name this one
        // 'name (1)', which the clip's delete wouldn't find (#379): the clip's name is unique, so
        // such a file belongs to no clip and goes
        try {
            val files = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            cr.delete(files, MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Files.FileColumns.DISPLAY_NAME + " = ?",
                    arrayOf(Environment.DIRECTORY_DOCUMENTS + "/" + FOLDER + "%", name))
        } catch (_: Exception) {
            // another install's file: left as it is
        }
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

        /** The lens's intrinsics (TrackRules.Intrinsics) for a clip of [clipW] x [clipH] (as it
         *  plays) showing [shareW] x [shareH] of a [streamW] x [streamH] stream (sensor orientation)
         *  at [zoom], turned and mirrored from the sensor's frame as the turn and mirror arguments
         *  say (#376, #378). */
        fun intrinsics(cc: CameraCharacteristics?, focalMm: Float, zoom: Float, streamW: Int, streamH: Int,
                       clipW: Int, clipH: Int, shareW: Double, shareH: Double,
                       turn1: Int, mirror1: Boolean, turn2: Int, mirror2: Boolean, front: Boolean, sensorOrientation: Int): TrackRules.Intrinsics {
            val size = cc?.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
            val pix = cc?.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val act = cc?.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)
            val calib = cc?.get(CameraCharacteristics.LENS_INTRINSIC_CALIBRATION)
            val dist = cc?.get(CameraCharacteristics.LENS_DISTORTION)
            val aw = act?.width() ?: 4000
            val ah = act?.height() ?: 3000
            return TrackRules.Intrinsics(focalMm, size?.width ?: 6.4f, size?.height ?: 4.8f, pix?.width ?: aw, pix?.height ?: ah,
                    aw, ah, zoom.toDouble(), streamW, streamH, clipW, clipH, shareW, shareH,
                    turn1, mirror1, turn2, mirror2, calib?.takeIf { it.size >= 4 && it[0] > 0 }, dist, sensorOrientation, front)
        }
    }
}
