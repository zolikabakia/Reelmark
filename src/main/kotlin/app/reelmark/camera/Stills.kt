package app.reelmark.camera

import android.os.SystemClock
import android.util.Log
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.StillWriter
import net.sourceforge.opencamera.cameracontroller.RawImage
import java.util.concurrent.Executors

/** Stills (the Still tool): a grab of the current frame from the recording pipeline, upright,
 *  the full stream, with the clip's look when "Look recorded" is on, saved in the chosen format
 *  (also while recording). DNG is the engine's RAW capture: the engine switches to its photo mode
 *  for that one picture and back (a second or two without a picture). */
internal class Stills(private val a: CineActivity) {
    /** A DNG is being taken: the engine is (or goes) into photo mode with RAW on. */
    @Volatile var wantRaw = false
        private set
    @Volatile private var busy = false
    /** Stills saved and failed since start (UI thread; the record test reports them). */
    var saved = 0
        private set
    var failed = 0
        private set
    private var dngName = ""
    private val giveUp = Runnable { finishDng("The DNG wasn't taken") }

    fun shoot() {
        if (busy) return
        val fmt = Formats.Still.of(Prefs.str(Prefs.STILL_FORMAT))
        val lens = a.currentLens
        if (fmt == Formats.Still.DNG) {
            when {
                lens?.caps?.raw != true -> a.showToast("This lens doesn't offer RAW")
                a.isRecording -> a.showToast("Stop recording to take a DNG")
                else -> startDng()
            }
            return
        }
        val pl = a.pipelineOrNull()
        if (pl == null || !pl.isOk) {
            a.showToast("Stills aren't available: the video pipeline isn't running")
            return
        }
        busy = true
        val sideways = (lens?.sensorOrientation ?: 90) % 180 == 90
        val nw = if (sideways) pl.inputHeight else pl.inputWidth
        val nh = if (sideways) pl.inputWidth else pl.inputHeight
        val rot = a.recordRotation()
        val fullW = if (rot % 180 == 90) nh else nw
        val fullH = if (rot % 180 == 90) nw else nh
        // a JPEG XL during a take is made smaller, so it fits libjxl's recording budget (#202)
        val size = stillSize(fmt, fullW, fullH, a.isRecording)
        val w = size[0]
        val h = size[1]
        val smaller = w != fullW
        val mirror = lens != null && lens.front && !Prefs.bool(Prefs.MIRROR_FRONT)
        val plan = a.colour.plan
        val name = CineAppInterface.clipName()
        val applyLut = plan.recordLut && a.colour.lutUploaded()
        val recording = a.isRecording   // a JPEG XL during a take gets a smaller memory budget (#192)
        io.execute {
            // nothing a still does may stop the app or the take being recorded, not even running
            // out of memory with a large still during a 4K take (#176)
            var uri: android.net.Uri? = null
            try {
                val t0 = SystemClock.uptimeMillis()
                val bmp = pl.grab(w, h, FramePipeline.mapping(nw, nh, rot, mirror, w, h), plan.active, applyLut)
                val t1 = SystemClock.uptimeMillis()
                val bytes = try {
                    if (oomForTest) throw OutOfMemoryError("still_oom test hook")
                    bmp?.let { StillWriter.encode(it, fmt, recording = recording) }
                } finally {
                    bmp?.recycle()
                }
                val t2 = SystemClock.uptimeMillis()
                uri = bytes?.let { b -> StillWriter.save(a, name, fmt) { it.write(b) } }
                Log.i(TAG, "still ${fmt.title} ${w}x$h: grab ${t1 - t0} ms, encode ${t2 - t1} ms, " +
                        "${bytes?.size ?: 0} bytes" + if (uri == null) " (failed)" else "")
            } catch (e: Throwable) {
                Log.w(TAG, "still ${fmt.title} ${w}x$h failed: $e")
            }
            val ok = uri != null
            a.ui.post {
                if (ok) saved++ else failed++
                busy = false
                a.showToast(if (ok) "Still saved: ${fmt.title}, ${w}x$h" + (if (smaller) " (smaller while recording)" else "")
                else "The ${fmt.title} still couldn't be made")
            }
        }
    }

    private fun startDng() {
        busy = true
        wantRaw = true
        dngName = CineAppInterface.clipName()
        a.ui.postDelayed(giveUp, 10_000)
        a.preview.switchVideo(false, false)   // photo mode, RAW on (CineAppInterface.getRawPref)
    }

    /** The camera is set up: in photo mode for a DNG, take it. */
    fun onCameraSetup() {
        if (wantRaw && !a.preview.isVideo)
            a.preview.takePicturePressed(false, false)
    }

    /** The engine's RAW frame (its thread). */
    fun onRaw(raw: RawImage) {
        val uri = try {
            StillWriter.save(a, dngName, Formats.Still.DNG) { raw.writeImage(it) }
        } finally {
            raw.close()
        }
        a.ui.post { finishDng(if (uri != null) "Still saved: DNG (RAW)" else "The DNG couldn't be saved") }
    }

    private fun finishDng(message: String) {
        a.ui.removeCallbacks(giveUp)
        if (!wantRaw) return
        wantRaw = false
        busy = false
        if (!a.preview.isVideo)
            a.preview.switchVideo(false, false)   // back to video
        a.showToast(message)
    }

    companion object {
        private const val TAG = "Reelmark"

        /** The most pixels a JPEG XL still taken during a take gets: libjxl needs about 25 bytes
         *  a pixel while encoding (a float copy and coefficient planes), so 4.2 MP stays within
         *  the 192 MB recording budget, where a 4K frame (8.3 MP) might not (#202; to be measured
         *  on a 4K phone). */
        const val JXL_RECORDING_PIXELS = 4_200_000L

        /** A still's size: the full frame, except a JPEG XL during a take larger than
         *  [JXL_RECORDING_PIXELS], which keeps its shape and fits within it, even sides (pure,
         *  unit-tested, #202). */
        fun stillSize(fmt: Formats.Still, w: Int, h: Int, recording: Boolean): IntArray {
            val px = w.toLong() * h
            if (fmt != Formats.Still.JXL || !recording || px <= JXL_RECORDING_PIXELS) return intArrayOf(w, h)
            val k = kotlin.math.sqrt(JXL_RECORDING_PIXELS.toDouble() / px)
            return intArrayOf((w * k).toInt() and 1.inv(), (h * k).toInt() and 1.inv())
        }

        /** Debug builds' test hook (still_oom): every still's encode runs out of memory (#176). */
        @Volatile var oomForTest = false

        private val io = Executors.newSingleThreadExecutor { r -> Thread(r, "rm-still").apply { isDaemon = true } }
    }
}
