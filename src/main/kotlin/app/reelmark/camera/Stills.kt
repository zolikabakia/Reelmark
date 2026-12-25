package app.reelmark.camera

import android.os.SystemClock
import android.util.Log
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Transfer
import app.reelmark.camera.rec.ClipRecorder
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

    /** Stills grabbed and waiting to be encoded and saved (A4). */
    private val pending = java.util.concurrent.atomic.AtomicInteger(0)

    /** Stills still being encoded and saved (the record test waits for them, A4). */
    fun pendingCount() = pending.get()

    /** Debug check (hlg_convert_check, 1.1.8, #471): one frame grabbed plain and through the GPU's HLG
     *  to Rec.709 conversion; the plain one converted on the CPU by Transfer.hlgTo709 must match the
     *  GPU's within a level or two. The emulator has no HLG, so its SDR picture stands in for HLG
     *  code values: what is checked is the conversion's arithmetic on the GPU. */
    fun hlgConvertCheckForTest() {
        val pl = a.pipelineOrNull() ?: return Unit.also { Log.w(TAG, "HLG to Rec.709 check (#471): no pipeline") }
        val sideways = (a.currentLens?.sensorOrientation ?: 90) % 180 == 90
        val nw = if (sideways) pl.inputHeight else pl.inputWidth
        val nh = if (sideways) pl.inputWidth else pl.inputHeight
        val rot = a.recordRotation()
        val w = 320
        val h = maxOf(2, (320L * (if (rot % 180 == 90) nw else nh) / maxOf(1, if (rot % 180 == 90) nh else nw)).toInt())
        io.execute {
            val map = FramePipeline.mapping(nw, nh, rot, false, w, h)
            val plain = pl.grab(w, h, map, false, false)
            val gpu = pl.grab(w, h, map, false, false, ColourPlan.Convert.HLG_TO_709)
            if (plain == null || gpu == null) {
                Log.w(TAG, "HLG to Rec.709 check (#471): no grab")
                return@execute
            }
            var sum = 0.0
            var worst = 0
            var meanPlain = 0.0
            var meanGpu = 0.0
            var meanCpu = 0.0
            val n = w * h
            for (y in 0 until h) for (x in 0 until w) {
                val p = plain.getPixel(x, y)
                val g = gpu.getPixel(x, y)
                val c = Transfer.hlgTo709(((p shr 16) and 255) / 255.0, ((p shr 8) and 255) / 255.0, (p and 255) / 255.0)
                val cpu = intArrayOf((c[0] * 255 + 0.5).toInt(), (c[1] * 255 + 0.5).toInt(), (c[2] * 255 + 0.5).toInt())
                val gg = intArrayOf((g shr 16) and 255, (g shr 8) and 255, g and 255)
                for (k in 0..2) {
                    val d = kotlin.math.abs(cpu[k] - gg[k])
                    sum += d
                    if (d > worst) worst = d
                }
                meanPlain += (((p shr 8) and 255)) / n.toDouble()
                meanGpu += gg[1] / n.toDouble()
                meanCpu += cpu[1] / n.toDouble()
            }
            Log.i(TAG, String.format(java.util.Locale.US,
                    "HLG to Rec.709 check (#471): %d pixels, GPU against CPU: mean %.2f, worst %d levels; green means: plain %.1f, GPU %.1f, CPU %.1f",
                    n, sum / (3.0 * n), worst, meanPlain, meanGpu, meanCpu))
        }
    }

    fun shoot() {
        if (busy) return
        val chosen = Formats.Still.of(Prefs.str(Prefs.STILL_FORMAT))
        // a format too slow on this phone is saved as JPEG, and the person is told why (0.5.2)
        val fmt = StillSpeed.usable(chosen, a.isRecording)
        if (fmt != chosen) a.showToast("${chosen.title} is too slow on this phone: saving JPEG")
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
        // while takes go straight from the camera the pipeline gets no frames: its last one would be
        // old or black (#335)
        TakeKind.stillRefusal(a.directNow, a.sessionFeedsPipeline())?.let {
            Log.i(TAG, "still refused: $it (#335)")
            a.showToast(it)
            return
        }
        // only the grab holds the Still tool; encoding waits in a queue, so a slow HEIC or AVIF
        // (5 s each on the test phone) no longer turns the next still away (A4: 1 of 3 saved)
        if (!queueAccepts(pending.get())) {
            Log.i(TAG, "still refused: ${pending.get()} still being saved")
            a.showToast("Still not taken: ${pending.get()} stills are still being saved")
            return
        }
        busy = true
        pending.incrementAndGet()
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
            val t0 = SystemClock.uptimeMillis()
            val bmp = try {
                // a still from an HLG session is written as sRGB: turned into Rec.709 SDR first when no
                // look or log converts it (1.1.8, #471)
                val conv = if (plan.active) null else ClipRecorder.derivedConvertNow(null).takeIf { it != ColourPlan.Convert.NONE }
                if (conv != null) Log.i(TAG, "still ${fmt.title} converted from HLG to Rec.709 SDR (#471)")
                pl.grab(w, h, FramePipeline.mapping(nw, nh, rot, mirror, w, h, DigitalZoom.factor), plan.active, applyLut, conv)
            } catch (e: Throwable) {
                Log.w(TAG, "still ${fmt.title} ${w}x$h: grab failed: $e")
                null
            }
            val t1 = SystemClock.uptimeMillis()
            a.ui.post { busy = false }   // the next still can be grabbed now
            if (bmp == null) {
                done(false, fmt, w, h, smaller)
                return@execute
            }
            encodeWork.execute {
                var uri: android.net.Uri? = null
                try {
                    val t2 = SystemClock.uptimeMillis()
                    val bytes = try {
                        if (oomForTest) throw OutOfMemoryError("still_oom test hook")
                        StillWriter.encode(bmp, fmt, recording = recording)
                    } finally {
                        bmp.recycle()
                    }
                    val t3 = SystemClock.uptimeMillis()
                    uri = bytes?.let { b -> StillWriter.save(a, name, fmt) { it.write(b) } }
                    Log.i(TAG, "still ${fmt.title} ${w}x$h: grab ${t1 - t0} ms, waited ${t2 - t1} ms, encode ${t3 - t2} ms, " +
                            "${bytes?.size ?: 0} bytes" + if (uri == null) " (failed)" else "")
                } catch (e: Throwable) {
                    Log.w(TAG, "still ${fmt.title} ${w}x$h failed: $e")
                }
                done(uri != null, fmt, w, h, smaller)
            }
        }
    }

    private fun done(ok: Boolean, fmt: Formats.Still, w: Int, h: Int, smaller: Boolean) {
        pending.decrementAndGet()
        a.ui.post {
            if (ok) saved++ else failed++
            a.showToast(if (ok) "Still saved: ${fmt.title}, ${w}x$h" + (if (smaller) " (smaller while recording)" else "")
            else "The ${fmt.title} still couldn't be made")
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
        // Reelmark's own DNG writer, as in the photo mode (#273): Android's DngCreator refused the
        // emulator's metadata (closes the image)
        val uri = PhotoSaver.saveDng(a, PhotoSaver.RawFrame.of(raw), dngName, null)   // copied out at once (#354)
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

        /** Stills that may wait to be encoded at once: a few frames' memory (a 4K frame is 33 MB). */
        const val QUEUE_MAX = 3

        /** Whether another still may be grabbed while [pending] are being encoded (A4). Pure. */
        fun queueAccepts(pending: Int) = pending < QUEUE_MAX

        /** One encoder thread: stills are encoded one after another, never side by side; below the
         *  screen and the recorder, but not the lowest (0.5.2: a HEIC during a take took 12-14 s). */
        private val encodeWork = Executors.newSingleThreadExecutor { r -> Thread(r, "rm-still-encode").apply { priority = Thread.NORM_PRIORITY - 2 } }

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

/** How long HEIC and AVIF take on this phone (0.5.2): the last encode's milliseconds per
 *  megapixel, kept until the app is updated; Formats greys a format out past
 *  [Formats.SLOW_MS_PER_MP], with the reason. */
internal object StillSpeed {
    private const val VERSION_KEY = "still_speed_version"

    /** Photo figures and figures taken during a take are kept apart (#340): an encoder busy with
     *  the recording took 12-14 s a still on the test phone, which mustn't grey HEIC out for Photo. */
    private fun key(s: Formats.Still, recording: Boolean = false) = "still_ms_mp_" + s.key + if (recording) "_take" else "_photo"

    /** How many of the last figures are kept; the best of them counts (#340: one slow encode among
     *  fast ones doesn't grey a format out). */
    const val KEPT = 3

    /** The figures after [v] is added to [last]: the newest [KEPT]. Pure; unit-tested. */
    fun push(last: List<Int>, v: Int): List<Int> = (last + v).takeLast(KEPT)

    /** The figure that counts: the best (fastest) of the last ones, 0 when none. Pure; unit-tested. */
    fun best(last: List<Int>): Int = last.filter { it > 0 }.minOrNull() ?: 0

    private fun read(s: Formats.Still, recording: Boolean): List<Int> =
            Prefs.sp.getString(key(s, recording), "").orEmpty().split(',').mapNotNull { it.trim().toIntOrNull() }

    /** Milliseconds per megapixel for [ms] over [pixels]; an encode stopped for slowness counts
     *  as too slow whatever it measured. Pure; unit-tested. */
    fun msPerMp(ms: Long, pixels: Long, tooSlow: Boolean): Int {
        val v = if (pixels <= 0) 0 else (ms * 1_000_000L / pixels).toInt()
        return if (tooSlow) maxOf(v, Formats.SLOW_MS_PER_MP + 1) else v
    }

    fun record(s: Formats.Still, ms: Long, pixels: Long, tooSlow: Boolean, recording: Boolean) {
        val v = msPerMp(ms, pixels, tooSlow)
        store(s, v, recording)
        val counts = figure(s, recording)
        Log.i("Reelmark", "${s.title}${if (recording) " during a take" else ""}: $ms ms for %.1f MP, $v ms per MP (counts: $counts)"
                .format(java.util.Locale.US, pixels / 1e6) +
                if (Formats.slowWhy(counts).isNotEmpty()) " (too slow: greyed out" + (if (recording) " during takes" else "") +
                        "; tried again every ${RETRY_EVERY}th time, and by the self-test)" else "")
    }

    /** Adds [msPerMp] to [s]'s last figures, for this version of the app ([recording]: during a take). */
    fun store(s: Formats.Still, msPerMp: Int, recording: Boolean = false) {
        if (Prefs.sp.getInt(VERSION_KEY, 0) != net.sourceforge.opencamera.BuildConfig.VERSION_CODE) {
            // another version's figures don't count: start afresh
            val e = Prefs.edit()
            for (f in listOf(Formats.Still.HEIC, Formats.Still.AVIF)) for (r in listOf(false, true)) e.remove(key(f, r))
            e.putInt(VERSION_KEY, net.sourceforge.opencamera.BuildConfig.VERSION_CODE).apply()
        }
        Prefs.edit().putString(key(s, recording), push(read(s, recording), msPerMp).joinToString(",")).apply()
    }

    /** The figure that counts for [s] (0 = not measured in this version). */
    fun figure(s: Formats.Still, recording: Boolean = false): Int =
            if (Prefs.sp.getInt(VERSION_KEY, 0) != net.sourceforge.opencamera.BuildConfig.VERSION_CODE) 0 else best(read(s, recording))

    /** [s], or JPEG where [s] is too slow on this phone ([recording]: during a take, by the take's
     *  own figures; a format chosen before it was measured). */
    /** A format greyed out for slowness is tried again every [RETRY_EVERY]th time it is asked for
     *  (#360: nothing measured it again), so a fast figure can bring it back. */
    const val RETRY_EVERY = 5
    private val asked = HashMap<String, Int>()

    /** For unit tests: the retry counts start afresh. */
    internal fun resetRetries() = synchronized(asked) { asked.clear() }

    /** Whether the [n]th request for a slow format is a retry. Pure; unit-tested. */
    fun retryDue(n: Int): Boolean = n > 0 && n % RETRY_EVERY == 0

    fun usable(s: Formats.Still, recording: Boolean = false): Formats.Still {
        if (Formats.slowWhy(figure(s, recording)).isEmpty()) return s
        val k = key(s, recording)
        val n = synchronized(asked) { ((asked[k] ?: 0) + 1).also { asked[k] = it } }
        return if (retryDue(n)) s else Formats.Still.JPEG
    }

    /** The figures of this version of the app (Photo's, or during takes). */
    fun map(recording: Boolean = false): Map<Formats.Still, Int> =
            listOf(Formats.Still.HEIC, Formats.Still.AVIF).associateWith { figure(it, recording) }.filterValues { it > 0 }
}
