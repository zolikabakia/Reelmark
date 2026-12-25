package app.reelmark.camera.rec

import app.reelmark.camera.ProxyFlag

import android.content.ContentValues
import android.content.Context
import android.location.Location
import android.media.AudioDeviceInfo
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.StatFs
import android.os.SystemClock
import android.provider.MediaStore
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.abs
import kotlin.math.roundToInt

/** Records clips through [FramePipeline]. The next clip is always prepared in advance (its file,
 *  its MediaRecorder and its encoder surface hooked to the pipeline), so pressing record only
 *  starts a ready recorder. A proxy (a small video-only H.264 copy, recorded at the same time)
 *  gets the clip's sound added when the clip ends, in the background.
 *
 *  A take never stops at the file-size limit: near the limit the recorder continues seamlessly
 *  into a new file ("_p2", "_p3", ...), each part saved as it closes (#82).
 *
 *  All MediaRecorder work happens on this class's own thread ("rm-rec"); the proxy copy on another.
 */
class ClipRecorder(c: Context, private val pipeline: FramePipeline, private val listener: Listener, private val ui: Handler) {

    /** What to record. [codec]: chosen in the settings; whether the phone can encode it at this
     *  size is decided on the recorder thread when the recorder is built (#115, #136), and the
     *  prepared clip keeps a copy with [chosen] set to what it really records. [cameraId]: the
     *  camera's id, for its HDR recording profile. */
    data class Spec(
            val width: Int = 1280,
            val height: Int = 720,
            val fps: Int = 24,
            val bitrate: Int = 2_000_000,
            val codec: Formats.VideoCodec = Formats.VideoCodec.H264,
            val audio: Boolean = false,
            val audioSource: Int = MediaRecorder.AudioSource.CAMCORDER,
            val channels: Int = 2,
            val sampleRate: Int = 48000,
            val audioBitrate: Int = 192000,
            val mic: AudioDeviceInfo? = null,
            val proxy: Boolean = false,
            val cameraId: String = "",
            val chosen: Formats.VideoCodec? = null,
            /** Straight from the camera into the encoder's surface, no GPU pipeline (#261, #162). */
            val direct: Boolean = false,
            /** A direct take's orientation tag (the camera's frame isn't turned by the GPU). */
            val rotation: Int = 0,
            /** Frames a second the camera delivers when not [fps]: slow motion (more) or a
             *  timelapse (fewer); 0 = [fps]. */
            val captureRate: Double = 0.0,
            /** The lens gives HLG10 (Android 13+): a direct HLG take asks the camera for it. */
            val hlgCamera: Boolean = false,
            /** The lens gives a 10-bit picture a direct take can record (HLG10, HDR10 or HDR10+,
             *  Android 13+; never in slow motion): a direct 10-bit take needs it (0.5.2). */
            val tenBitCamera: Boolean = false,
            /** 23.976 / 29.97 ... instead of the whole rate (#299): the pipeline paces the frames. */
            val fractional: Boolean = false,
    ) {
        /** The same recording settings (the microphone by its id; [chosen] is the recorder's; the
         *  audio bitrate follows the camera profile and is not compared, as before). */
        internal fun sameAs(o: Spec?) = o != null && key() == o.key() && mic?.id == o.mic?.id

        private fun key() = copy(mic = null, chosen = null, audioBitrate = 0)

        override fun toString() = "${width}x$height@" + app.reelmark.camera.TakeKind.rateLabel(fps, fractional) + " " + (chosen ?: codec).title + " " + bitrate / 1000 + "kb/s" +
                (if (audio) " audio ${channels}ch ${sampleRate}Hz" else " no audio") + (if (proxy) " +proxy" else "") +
                (if (direct) " direct (turn $rotation)" else "") +
                (if (captureRate > 0 && kotlin.math.abs(captureRate - fps) > 0.01) " captured at %.2f fps".format(java.util.Locale.US, captureRate) else "")
    }

    /** Turns the camera's feed into a direct take's surface on or off (set by the screen; true
     *  when it was changed). Called on the recorder thread. */
    @Volatile var directFeed: ((Boolean) -> Boolean)? = null

    /** What the screen hears. Every call arrives on the UI thread except onFirstFrame. The state
     *  calls are exact (#78): a start ends in onStarted or onStartFailed, a stop in onStopped, or
     *  onIdle when there was nothing to stop; onWarning never changes the state. */
    interface Listener {
        fun onStarted(pressToStartMs: Long)

        /** The start didn't happen: nothing is recording. */
        fun onStartFailed(message: String)

        /** The first frame reached the clip (called on the GL thread). */
        fun onFirstFrame(pressToFrameMs: Long)

        /** [uri] of the finished take's last part, or null if it failed. Sent before any proxy
         *  work, so the screen is free at once. */
        fun onStopped(uri: Uri?, durationMs: Long)

        /** A stop was asked for but nothing was recording (e.g. the start had failed). */
        fun onIdle()

        /** A finished part of a take that continues in a new file (#82). */
        fun onPartSaved(uri: Uri, part: Int)

        /** Something to tell the person; the recording state doesn't change. */
        fun onWarning(message: String)

        /** What a clip can really be recorded as has changed (the GPU refused HLG): the screen
         *  sets the camera and the pipeline up for it again before the next clip (#205). */
        fun onRecordedCodecChanged() {}

        /** A direct take is prepared: the camera's session must carry [surface] (the encoder's
         *  own) before the press (#261). */
        fun onDirectSurface(surface: android.view.Surface) {}

        /** The take was paused or goes on (0.5.1). */
        fun onPaused(paused: Boolean) {}
    }

    /** One prepared recording: file + recorder + pipeline target. */
    private class Slot(val spec: Spec, val location: Location?, val limit: Long) {
        var mr: MediaRecorder? = null
        /** A VP9 take's own writer (#299) instead of [mr]. */
        var webm: WebmWriter? = null
        var uri: Uri? = null
        var pfd: ParcelFileDescriptor? = null
        var target: FramePipeline.Target? = null
        /** A direct take's encoder surface, as handed to the camera (#261). */
        var surface: android.view.Surface? = null
        // roll-over (#82)
        var part = 1
        var nextUri: Uri? = null
        var nextPfd: ParcelFileDescriptor? = null
        val parts = ArrayList<Uri>()          // every part of the take, in order
        var nextPartTried = false             // a failed attempt was made (#130)
        var nextPartProblem: String? = null   // why the next part couldn't be opened, for the message
        // proxy
        var pmr: MediaRecorder? = null
        // every piece, in order (#108); read by the UI thread's storage guard too (#241)
        val proxyPieces = java.util.concurrent.CopyOnWriteArrayList<File>()
        var nextProxy: File? = null           // the piece the proxy recorder will move into
        var proxyCut = false                  // the proxy stopped before the take ended
        var ptarget: FramePipeline.Target? = null
    }

    private val context: Context = c.applicationContext
    private val thread = HandlerThread("rm-rec").apply { start() }
    private val h = Handler(thread.looper)
    private val proxyWork = Executors.newSingleThreadExecutor()
    @Volatile private var ready: Slot? = null    // prepared, waiting for the press
        set(v) {
            field = v
            // only for a slot built for the newest request: an older build finishing on rm-rec
            // never overwrites what the UI cleared for a pending prepare (#230, #236)
            proxyFlag.publish(v?.spec?.proxy, v?.ptarget != null)   // atomically with the newest request (#246)
        }

    /** The prepared direct take's encoder surface, or null (#359: the press waits until the camera's
     *  session carries it). */
    val preparedDirectSurface: android.view.Surface? get() = ready?.takeIf { it.spec.direct }?.surface

    /** Whether the prepared take really has a proxy (null: none prepared yet): the press rule,
     *  the notes and the proxy's look go by this, not by the Proxy setting, since the recorder
     *  drops a proxy it can't prepare (#215). */
    val preparedProxy: Boolean? get() = proxyFlag.current
    private val proxyFlag = ProxyFlag()

    /** Whether the take now recording really has a proxy: one that failed to start was dropped (#215). */
    @Volatile var startedWithProxy = false
        private set
    @Volatile private var recording: Slot? = null   // running
    @Volatile var isRecording = false
        private set
    private var startUptime = 0L
    @Volatile private var wanted: Spec? = null   // set on the calling thread, read on rm-rec (#236)
    @Volatile private var location: Location? = null
    private var pendingName: String? = null
    /** Set on the recorder thread by release(); read there only. */
    private var released = false

    init {
        // temp files a killed process left behind (#75); recent ones may belong to a screen that
        // is still finishing a take, so only old ones go
        h.post {
            val n = sweepOnce(listOf(context.cacheDir, proxyDir()), System.currentTimeMillis())
            if (n > 0)
                Log.i(TAG, "deleted $n stale proxy temp file(s)")
        }
    }

    /** What the last take that started really recorded (its codec as chosen, direct or not, its
     *  capture rate): the record test reports it, so phone-test can tell a clip the phone can't make
     *  by design from a failure (#349). */
    @Volatile var lastStartedSpec: Spec? = null
        private set

    /** The first frame's time of the take recording now (0 before it), monotonic ns; a take
     *  straight from the camera, whose frames the app doesn't see, counts from its start (#297). */
    fun firstFrameStampNs(): Long {
        val s = recording ?: return 0L
        return clock.zero(s.target?.firstStampNs ?: 0L, s.spec.direct)
    }

    /** The take's zero and pauses in monotonic ns, started by both kinds of take (#375, #381). */
    private val clock = app.reelmark.camera.TrackRules.TakeClock()

    /** Time paused so far in the take recording now, ms (pauses left out of the clip, #297). */
    fun pausedTotalMs(): Long = pausedTotal

    /** The same in ns, on the frames' clock (#381). */
    fun pausedTotalNs(): Long = clock.pausedTotalNs

    /** The number of the clip's frame showing at monotonic [ns], from the frames' stamps; -1 for a
     *  take straight from the camera (the app doesn't see its frames) (#381). */
    fun frameAtNs(ns: Long): Long = recording?.target?.ring?.frameAt(ns) ?: -1L

    /** The take is paused (0.5.1): one clip, its recorders paused together, the time left out. */
    @Volatile var isPaused = false
        private set
    @Volatile private var pausedAt = 0L
    @Volatile private var pausedTotal = 0L

    /** The take's recorded time: the pauses are left out, so the timecode runs on from where it stopped. */
    fun elapsedMs(): Long = if (isRecording) recordedMs(startUptime, SystemClock.uptimeMillis(), pausedTotal, if (isPaused) pausedAt else -1) else 0

    /** Pauses the take: the clip and its proxy together (MediaRecorder.pause). */
    fun pause() {
        h.post {
            val s = recording ?: return@post
            if (isPaused) return@post
            try {
                // a timelapse: the pipeline holds its frames and its clock (0.5.2), as its stamps
                // aren't real time, which the recorder's own pause goes by
                if (s.target?.lapseNs ?: 0L > 0L) {
                    s.target?.held = true
                    s.ptarget?.held = true
                } else {
                    s.mr?.pause()
                    s.webm?.pause()
                    s.pmr?.pause()
                    // a WebM take: nothing drawn into its encoder while paused (#397)
                    if (s.webm != null) s.target?.held = true
                }
                pausedAt = SystemClock.uptimeMillis()
                clock.pause(System.nanoTime())
                s.target?.counting = false
                isPaused = true
                Log.i(TAG, "take paused at ${pausedAt - startUptime - pausedTotal} ms")
                ui.post { listener.onPaused(true) }
            } catch (e: RuntimeException) {
                Log.w(TAG, "pause failed", e)
                ui.post { listener.onWarning("The take couldn't be paused") }
            }
        }
    }

    /** Goes on with the paused take in the same clip. */
    fun resume() {
        h.post {
            val s = recording ?: return@post
            if (!isPaused) return@post
            try {
                if (s.target?.lapseNs ?: 0L > 0L) {
                    s.target?.held = false
                    s.ptarget?.held = false
                } else {
                    s.mr?.resume()
                    s.webm?.resume()   // asks the encoder for a key frame first (#397)
                    s.pmr?.resume()
                    // frames exposed before the resume stay out, so the key frame isn't dropped (#440)
                    if (s.webm != null) s.target?.release(System.nanoTime(), SystemClock.elapsedRealtimeNanos())
                }
                pausedTotal += SystemClock.uptimeMillis() - pausedAt
                clock.resume(System.nanoTime())
                s.target?.counting = true
                isPaused = false
                Log.i(TAG, "take resumed (paused ${pausedTotal} ms in all)")
                ui.post { listener.onPaused(false) }
            } catch (e: RuntimeException) {
                Log.w(TAG, "resume failed", e)
                ui.post { listener.onWarning("The take couldn't go on: stop and record again") }
            }
        }
    }

    /** Peak microphone level since the last call while recording: 0..32767 from MediaRecorder,
     *  0..32768 on the WebM path (its full scale, WebmWriter.FULL_SCALE, #464). */
    fun maxAmplitude(): Int {
        val s = recording ?: return 0
        s.webm?.let { return if (s.spec.audio) it.maxAmplitude() else 0 }
        val mr = s.mr ?: return 0   // read once: the recorder thread may clear it (#97)
        return try {
            if (s.spec.audio) mr.maxAmplitude else 0
        } catch (e: RuntimeException) {
            0
        }
    }

    /** The sound since the last call: its peak and rms (0..1), the rms -1 where the recorder
     *  gives only its peak (MediaRecorder) (#431). */
    /** The take recording (or prepared for the press) is a WebM one, whose levels carry the rms
     *  (1.1.8, #463: decided from the take, not by a probe that drained the level sum). */
    fun takeIsWebm(): Boolean = (recording ?: ready)?.webm != null

    fun levels(): DoubleArray {
        val s = recording ?: return doubleArrayOf(0.0, -1.0)
        s.webm?.let { return if (s.spec.audio) it.levels() else doubleArrayOf(0.0, 0.0) }
        val mr = s.mr ?: return doubleArrayOf(0.0, -1.0)
        return try {
            doubleArrayOf(if (s.spec.audio) mr.maxAmplitude / 32767.0 else 0.0, -1.0)
        } catch (e: RuntimeException) {
            doubleArrayOf(0.0, -1.0)
        }
    }

    fun framesRecorded(): Long = recording?.target?.frames ?: 0   // read once (#97)

    /** The take's picture as it was mapped at its start (natural width and height, turn, mirror), to map it
     *  again when Reelmark's zoom changes during the take (1.3.0, #498). */
    @Volatile private var mapArgs: IntArray? = null

    /** Reelmark's own zoom changed: a take under way (and its proxy) follows it from the next frame. */
    fun zoomChanged() {
        val s = recording ?: return
        val m = mapArgs ?: return
        if (s.spec.direct) return
        val tex = FramePipeline.mapping(m[0], m[1], m[2], m[3] == 1, s.spec.width, s.spec.height, app.reelmark.camera.DigitalZoom.factor)
        s.target?.tex = tex
        s.ptarget?.tex = tex
    }

    /** The bytes of the take's proxy pieces so far, which the proxy needs again when it is
     *  written out after the stop (#241); 0 without a take or a proxy. */
    fun pendingProxyBytes(): Long = pendingProxyBytes(queuedProxyBytes.get(), recording?.let { pendingProxyBytes(it) } ?: 0)

    /** Whether the take now recording has a proxy (for the time-left readout, #252). */
    fun recordingWithProxy(): Boolean = recording?.ptarget != null

    fun setLocation(l: Location?) {
        location = l
    }

    // ---- preparing ----

    /** Make sure a clip with this spec is prepared (cheap if it already is). A prepared clip is
     *  rebuilt when the phone has moved (#62, #138), or when the size limit the free space allows
     *  now differs by more than 10 % from the one it was set up with (#96). */
    fun prepare(spec: Spec) {
        wanted = spec
        // a take with the other proxy choice is being prepared: until it is, the press goes by the
        // setting, which start() builds from (#230)
        proxyFlag.request(spec.proxy)   // the newest request and the flag change together (#246)
        h.post {
            if (isRecording)
                return@post   // prepared again when the recording ends
            val r = ready
            if (r != null && r.spec.sameAs(spec) && !moved(r.location, location) && !limitChanged(r.limit, maxFileBytes())) {
                // nothing new: what is prepared stands, if it is what is wanted now (#230, #236)
                proxyFlag.publish(r.spec.proxy, r.ptarget != null)
                return@post
            }
            // the old slot is no longer the prepared one before it is thrown away, so a press meanwhile
            // is told 'press again' instead of failing (#368)
            ready = null
            discard(r)
            building = true
            try {
                ready = build(spec)
            } finally {
                building = false
            }
        }
    }

    /** A take is being built now (#370: the press waits for it rather than asking for another). */
    @Volatile var building = false
        private set

    /** Why the last direct take couldn't be prepared, or null (#370: the press says so). */
    @Volatile var lastDirectFailure: String? = null



    /** Throw away the prepared clip (when leaving the app or the camera changes). */
    fun unprepare() {
        h.post {
            discard(ready)
            ready = null
        }
    }

    // ---- recording ----

    /** Start recording now. [rotation] / [mirror] as in [FramePipeline.mapping]; [colour]: the clip
     *  goes through the colour pipeline (RM Log), [lut]: with the LUT baked in; [proxyLut]: the
     *  proxy with the LUT baked in, which can differ from the clip ("Look in proxy", #212). */
    fun start(pressUptime: Long, naturalW: Int, naturalH: Int, rotation: Int, mirror: Boolean, clipName: String,
              colour: Boolean = false, lut: Boolean = false, proxyLut: Boolean = lut) {
        h.post {
            if (isRecording)
                return@post
            if (ready == null)
                wanted?.let { ready = build(it) }
            val s = ready
            ready = null
            val mr = s?.mr
            if (s != null && mr != null && s.spec.direct) {
                startDirect(s, mr, pressUptime, clipName)
                return@post
            }
            val target = s?.target
            val webm = s?.webm
            if (s == null || (mr == null && webm == null) || target == null) {
                ui.post { listener.onStartFailed("The recorder isn't ready") }
                return@post
            }
            mapArgs = intArrayOf(naturalW, naturalH, rotation, if (mirror) 1 else 0)
            val tex = FramePipeline.mapping(naturalW, naturalH, rotation, mirror, s.spec.width, s.spec.height, app.reelmark.camera.DigitalZoom.factor)
            target.tex = tex
            target.onFirstFrame = { listener.onFirstFrame(SystemClock.uptimeMillis() - pressUptime) }
            // the clip and the proxy each get their own LUT flag: with "Look in proxy" the clip
            // stays RM Log while the proxy carries the look (#212)
            target.colour = colour
            target.applyLut = lut
            s.ptarget?.let {
                it.colour = colour
                it.applyLut = proxyLut
                // an HLG take's proxy is tagged BT.709: its HLG picture is turned into Rec.709 SDR
                // when no look or log is converting it already (1.1.8, #471)
                val d = derivedConvertNow(s.spec.chosen ?: s.spec.codec)
                it.convertOverride = if (!colour && d != app.reelmark.camera.colour.ColourPlan.Convert.NONE) d else null
                if (it.convertOverride != null) Log.i(TAG, "proxy converted from HLG to Rec.709 SDR (#471)")
            }
            if (s.ptarget != null && proxyLut != lut)
                Log.i(TAG, "proxy ${if (proxyLut) "with" else "without"} the look, clip ${if (lut) "with" else "without"} (#212)")
            s.ptarget?.tex = tex
            try {
                check(!testFailStart) { "start failure requested for a test" }
                if (webm != null) webm.start() else mr?.start()
            } catch (e: RuntimeException) {
                Log.e(TAG, "start failed", e)
                discard(s)
                ui.post { listener.onStartFailed("Recording could not start") }
                wanted?.let { ready = build(it) }
                return@post
            }
            s.pmr?.let { pmr ->
                try {
                    check(!testFailProxyStart) { "proxy start failure requested for a test" }
                    pmr.start()
                } catch (e: RuntimeException) {
                    // the proxy can't run: the clip itself still records (#36); a warning only (#78)
                    Log.w(TAG, "proxy start failed", e)
                    dropProxy(s)
                    ui.post { listener.onWarning("The proxy copy could not start; the clip is recording") }
                }
            }
            target.active = true
            s.ptarget?.active = true
            startedWithProxy = s.ptarget != null
            s.uri?.let { s.parts += it }
            began(s, pressUptime, clipName)
        }
    }

    /** A take began (both kinds, #375): its state, its clock for track mode, then the screen told. */
    private fun began(s: Slot, pressUptime: Long, clipName: String) {
        recording = s
        lastStartedSpec = s.spec
        isRecording = true
        startUptime = SystemClock.uptimeMillis()
        clock.start(System.nanoTime())
        isPaused = false
        pausedTotal = 0
        pendingName = clipName
        val ms = startUptime - pressUptime
        if (s.spec.direct) Log.i(TAG, "direct take started ${s.spec}")
        ui.post { listener.onStarted(ms) }
    }

    /** A direct take (#261, #162): the encoder starts, then the camera starts feeding its surface
     *  (one change of the repeating request; the session already carries it). */
    private fun startDirect(s: Slot, mr: MediaRecorder, pressUptime: Long, clipName: String) {
        try {
            check(!testFailStart) { "start failure requested for a test" }
            // the session must carry this take's own surface (rebuilt when it was prepared)
            check(s.surface != null && net.sourceforge.opencamera.cameracontroller.CameraController2.last_session_extra === s.surface) {
                "the camera session hasn't taken this take's surface yet"
            }
            mr.start()
            val fed = directFeed?.invoke(true) == true
            check(fed) { "the camera session doesn't carry this take's surface" }
        } catch (e: RuntimeException) {
            Log.e(TAG, "direct start failed", e)
            directFeed?.invoke(false)
            discard(s)
            ui.post { listener.onStartFailed("Recording could not start") }
            wanted?.let { ready = build(it) }
            return
        }
        s.uri?.let { s.parts += it }
        startedWithProxy = false
        began(s, pressUptime, clipName)
    }

    fun stop() {
        h.post { finish(null) }
    }

    /** End the running take: stop, keep or delete the file, report to the screen, then make the
     *  proxy in the background and prepare the next clip. [why] is told to the person when the
     *  recorder stopped by itself. With nothing running, reports onIdle (#78). Shared by stop(),
     *  the recorder's own limits and release() (#60). */
    private fun finish(why: String?) {
        val s = recording
        if (s == null) {
            ui.post { listener.onIdle() }
            return
        }
        // the take's recorded time, its pauses left out (0.5.1)
        val dur = elapsedMs()
        isPaused = false
        s.target?.active = false
        s.ptarget?.active = false
        // a direct take: the camera stops feeding the encoder first; its frames aren't counted
        // here, so a take of a few frames' length or more counts as having some
        if (s.spec.direct) directFeed?.invoke(false)
        var ok = if (s.spec.direct) dur >= 250 else (s.target?.frames ?: 0) > 0
        // A take that got no frame (a stop right after the start) is not kept, and stopping its
        // recorders fails only after about a second each: tell the screen now, not after that, so
        // a double press is over at once also with the proxy on (#31)
        val empty = !ok && s.part <= 1
        if (empty) {
            recording = null      // nothing is being recorded from here on
            isRecording = false
            ui.post {
                why?.let { listener.onWarning(it) }
                listener.onStopped(null, dur)
            }
        }
        var stopOk = true
        try {
            s.mr?.stop()
            s.webm?.stop()
        } catch (e: RuntimeException) {
            Log.w(TAG, "stop failed (no frames?)", e)
            stopOk = false
            ok = false
        }
        var proxyOk = false
        s.pmr?.let {
            try {
                it.stop()
                proxyOk = true
            } catch (e: RuntimeException) {
                Log.w(TAG, "proxy stop failed", e)
            }
        }
        // The recorder may have moved into the next file just before the stop, with its notice
        // still on the way: that file then holds the take's newest frames and is kept (#129).
        if ((s.nextPfd?.statSize ?: 0) > 0)
            partStarted()
        s.nextProxy?.takeIf { it.length() > 0 }?.let {
            s.proxyPieces += it
            s.nextProxy = null
        }
        recording = null
        isRecording = false
        release(s)
        dropNextPart(s)
        val name = pendingName
        var uri: Uri? = null
        val last = s.uri
        if (last != null && if (s.part <= 1) ok else stopOk) {
            uri = last
            publish(last, partName(name, s.part), if (s.spec.chosen?.webm == true) "webm" else "mp4")
        } else {
            // a later part whose stop failed is unreadable: not published, and the take ends with
            // the part before it, which is already saved (#111)
            deleteFile(last)
            s.parts.remove(last)
            if (s.part > 1)
                uri = s.parts.lastOrNull()
        }
        // the screen hears first: it is free again before any proxy work (#31, #37)
        if (!empty)
            ui.post {
                why?.let { listener.onWarning(it) }
                listener.onStopped(uri, dur)
            }
        // the proxy copy runs on its own thread; the next clip is prepared now (#37)
        if (s.proxyPieces.isNotEmpty()) {
            val pieces = ArrayList(s.proxyPieces)
            s.proxyPieces.clear()
            if (s.parts.isNotEmpty() && (proxyOk || s.proxyCut || pieces.size > 1)) {
                val spec = s.spec
                val parts = ArrayList(s.parts)
                // these pieces are written out again: their bytes count for the next take's guard and
                // the press check until the write-out has ended (#256)
                val queued = pieces.sumOf { it.length() }
                queuedProxyBytes.addAndGet(queued)
                val job = Runnable {
                    try {
                        makeProxies(spec, parts, pieces, name)
                        pieces.forEach(::deleteTemp)
                    } finally {
                        queuedProxyBytes.addAndGet(-queued)
                    }
                }
                try {
                    proxyWork.execute(job)
                } catch (e: RejectedExecutionException) {
                    job.run()   // closing down: make the proxy right here rather than lose it (#75)
                }
            } else {
                pieces.forEach(::deleteTemp)
            }
        }
        wanted?.let { ready = build(it) }
    }

    /** Leaving for good: finish a running take properly (its proxy included), throw away the
     *  prepared one, and only then shut down and run [then] (e.g. releasing the GPU pipeline the
     *  recorder still needs while finishing, #75, #95). */
    fun release(then: (() -> Unit)?) {
        val posted = h.post {
            wanted = null    // nothing more to prepare
            released = true  // ...not even by a message still queued behind this one
            finish(null)
            discard(ready)
            ready = null
            proxyWork.shutdown()   // after finish() queued its proxy: no RejectedExecution (#75)
            then?.invoke()
            thread.quitSafely()
        }
        if (!posted)
            then?.invoke()
    }

    // ---- roll-over at the size limit (#82) ----

    /** Near the limit: open the next part's file and hand it to the recorder. */
    private fun prepareNextPart() {
        val s = recording ?: return
        if (s.nextUri != null)
            return
        // the proxy pieces are written out again after the stop: their bytes stay free too (#241)
        if (storageFull(freeBytes(), pendingProxyBytes(queuedProxyBytes.get(), pendingProxyBytes(s)), STORAGE_RESERVE + s.limit / 4)) {
            Log.w(TAG, "not enough space for another part; the take will end at the limit")
            s.nextPartProblem = null   // the usual 'storage is nearly full' message is right
            return
        }
        try {
            check(!(testFailNextPart && !s.nextPartTried)) { "next part failure requested for a test" }
            val u = insertPending("RM_next_" + System.currentTimeMillis() + ".mp4", FOLDER)
            s.nextUri = u
            val pfd = context.contentResolver.openFileDescriptor(u, "rw") ?: error("no file for the next part")
            s.nextPfd = pfd
            s.mr?.setNextOutputFile(pfd.fileDescriptor)
            s.nextPartProblem = null
            Log.i(TAG, "next part ready (${s.part + 1})" + if (s.nextPartTried) " on a retry" else "")
        } catch (e: Exception) {
            Log.w(TAG, "can't prepare the next part; trying again in " + if (s.nextPartTried) "2 s" else "250 ms", e)
            dropNextPart(s)
            // the 'approaching' notice comes only once: keep trying while the part still has room,
            // and if it never works say what happened, not that storage is full (#130); the first
            // retry after 250 ms (the window before the limit can be short), then every 2 s (#149)
            val delay = if (s.nextPartTried) 2000L else 250L
            s.nextPartTried = true
            s.nextPartProblem = "The next file of the take could not be opened: the take was saved and stopped"
            h.postDelayed({ if (recording === s && s.nextUri == null) prepareNextPart() }, delay)
        }
    }

    /** The recorder moved into the next part: save the part just closed, carry on. */
    private fun partStarted() {
        val s = recording ?: return
        val next = s.nextUri ?: return
        val done = s.uri ?: return
        val donePart = s.part
        closeQuietly(s.pfd)
        publish(done, partName(pendingName, donePart))
        s.uri = next
        s.pfd = s.nextPfd
        s.nextUri = null
        s.nextPfd = null
        s.part++
        s.parts += next
        Log.i(TAG, "part $donePart saved, recording part ${s.part}")
        ui.post { listener.onPartSaved(done, donePart) }
    }

    private fun dropNextPart(s: Slot) {
        closeQuietly(s.nextPfd)
        deleteFile(s.nextUri)
        s.nextPfd = null
        s.nextUri = null
    }

    // ------------------------------------------------------------------------------------------

    private fun insertPending(displayName: String, folder: String, mime: String = "video/mp4"): Uri {
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Video.Media.MIME_TYPE, mime)
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + folder)
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        return context.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: error("no MediaStore entry")
    }

    private fun build(wantedSpec: Spec, forced: Formats.VideoCodec? = null): Slot? {
        if (released)
            return null   // a prepare queued just before release(): nothing to leave behind (#75)
        val t0 = SystemClock.uptimeMillis()
        // the codec is decided here, on the recorder thread: it may read the encoder list itself
        // if the start-up warm-up hasn't finished, so HEVC chosen is HEVC recorded (#136). The
        // pipeline's real surfaces count: 10-bit codecs need 10-bit ones (#187)
        // once the GPU has refused an HLG surface, HLG isn't tried again in this run (#187)
        val forceHlg = (FramePipeline.hlgRefusedForTest || forceHlgForTest) && !hlgSurfaceRefused   // test hooks (#187, #206)
        // a direct take has no GL surface between the camera and the encoder: only the encoders
        // and the lens decide (10-bit and HLG allowed, falling back to HEVC 8-bit and H.264, #261)
        val chosen = forced
                ?: (if (forceHlg && !wantedSpec.direct) Formats.VideoCodec.HDR_HLG else null)
                ?: if (wantedSpec.direct) directCodec(wantedSpec)
                else codecFor(wantedSpec, pipeline.hlgSurfaces && !hlgSurfaceRefused, pipeline.surfaces10)
        val size = "${wantedSpec.width}x${wantedSpec.height} at ${wantedSpec.fps} fps"
        if (chosen == null && wantedSpec.direct) {
            val why = whyDirect(wantedSpec, Formats.VideoCodec.H264)
            Log.w(TAG, "no encoder takes a direct $size: $why")
            lastDirectFailure = "no encoder takes $size: $why"
            if (warnedFallbacks.add("none/direct/$size"))
                ui.post { listener.onWarning("No encoder on this phone records $size ($why): choose another resolution or frame rate") }
            return null
        }
        if (chosen == null) {
            // nothing takes this size and rate on these surfaces: say why, naming the codec, never a
            // recorder that can't start (#188). With the screen's bit depth following the codec
            // really recorded (#204) this is only when not even H.264 takes the clip
            val why = Formats.why(if (pipeline.surfaces10) wantedSpec.codec else Formats.VideoCodec.H264, encoderList(), Build.VERSION.SDK_INT,
                    wantedSpec.width, wantedSpec.height, wantedSpec.fps, hlgLens(wantedSpec), pipeline.hlgSurfaces, pipeline.tenBitAvailable)
            Log.w(TAG, "no encoder takes $size on ${if (pipeline.surfaces10) 10 else 8}-bit surfaces: $why")
            if (warnedFallbacks.add("none/$size/${pipeline.surfaces10}"))
                ui.post {
                    listener.onWarning(if (pipeline.surfaces10) "${wantedSpec.codec.title} can't record $size here ($why): choose another frame rate, resolution or codec"
                    else "No encoder on this phone records $size ($why): choose another resolution or frame rate")
                }
            return null
        }
        val spec = wantedSpec.copy(chosen = chosen)
        // the person hears once per codec, size and rate that the chosen codec can't be used (#169)
        if (forced == null && spec.chosen != spec.codec && warnedFallbacks.add("${spec.codec}/$size")) {
            // the reason from what the GPU can do, not this screen's surfaces: an 8-bit screen chosen
            // because the 10-bit encoder can't take the rate names that rate (#204)
            // a direct take: the camera's and the encoder's reasons, never the GPU's (0.5.2: run 3
            // said "the GPU has no 10-bit surfaces" for a direct HLG take)
            val why = if (spec.direct) whyDirect(spec, spec.codec)
            else Formats.why(spec.codec, encoderList(), Build.VERSION.SDK_INT, spec.width, spec.height, spec.fps,
                    hlgLens(spec), pipeline.hlgSurfaces, pipeline.tenBitAvailable)
            val rates = encoderList().filter { it.mime.equals(spec.codec.mime, true) }
                    .joinToString { "%.0f".format(java.util.Locale.US, it.maxFps(spec.width, spec.height)) }
            Log.w(TAG, "${spec.codec.title} can't record $size here ($why; its encoders take up to $rates fps at that size): " +
                    "${chosen.title} instead")
            ui.post { listener.onWarning("${spec.codec.title} can't record $size here ($why): recording ${chosen.title}") }
        }
        val s = Slot(spec, location, maxFileBytes())
        // only an HLG-tagged target the GPU refuses, with the recorder prepared and the pipeline
        // working, turns HLG off for this run; any other failure tries HLG again next time (#206)
        var hlgTargetRefused = false
        if (spec.direct) return buildDirect(s, t0)
        if (spec.chosen == Formats.VideoCodec.VP9) return buildWebm(s, t0)
        try {
            check(pipeline.isOk) { "no video pipeline" }
            val u = insertPending("RM_next_" + System.currentTimeMillis() + ".mp4", FOLDER)
            s.uri = u
            val pfd = context.contentResolver.openFileDescriptor(u, "rw") ?: error("no file for the clip")
            s.pfd = pfd
            val mr = recorder(spec, false, pfd, null, s.limit)
            s.mr = mr
            if (spec.chosen == Formats.VideoCodec.HDR_HLG && hlgPrepareFailOnceForTest) {   // test hook (#206)
                hlgPrepareFailOnceForTest = false
                error("hlg_prepare_fail test hook: the HLG recorder's prepare fails")
            }
            mr.prepare()
            // an HLG clip's surface is tagged HLG, so the encoder writes what the GPU draws (#164)
            val hlg = spec.chosen == Formats.VideoCodec.HDR_HLG
            s.target = pipeline.addTarget(mr.surface, spec.width, spec.height, hlg, bt709 = !hlg) ?: run {
                hlgTargetRefused = hlg && pipeline.isOk
                error("the video pipeline refused the recorder")
            }
            s.target?.setLapse(app.reelmark.camera.TakeKind.lapseIntervalNs(spec.captureRate, spec.fps), spec.fps)
            s.target?.setPace(app.reelmark.camera.TakeKind.fractionalPace(spec.fps, spec.fractional))
        } catch (e: Exception) {
            Log.e(TAG, "prepare failed: $spec", e)
            discard(s)
            // an HLG-tagged surface this EGL refuses: once more, untagged, as H.264 on 8-bit
            // surfaces or HEVC 10-bit on 10-bit ones (#187, #199); only for that refusal (#206)
            if (hlgTargetRefused && forced == null) {
                hlgSurfaceRefused = true
                warnedFallbacks.add("${spec.codec}/$size")   // this message says it all (#187)
                val retry = Formats.fallbacks(Formats.VideoCodec.HDR_HLG, pipeline.surfaces10).drop(1).firstOrNull {
                    Formats.why(it, encoderList(), Build.VERSION.SDK_INT, spec.width, spec.height, spec.fps,
                            false, false, pipeline.surfaces10).isEmpty()
                }
                Log.w(TAG, "the HLG recording surface was refused: " + (retry?.let { "trying ${it.title}" } ?: "nothing else records here"))
                ui.post {
                    listener.onWarning("HLG can't be recorded here (the GPU refused its surface): " +
                            (retry?.let { "recording ${it.title}" } ?: "choose another codec"))
                }
                // the camera still sends HLG: a retry now would put HLG pixels in an untagged clip,
                // so the screen first asks the camera for SDR again, then prepares the fallback (#205)
                if (net.sourceforge.opencamera.cameracontroller.CameraController2.last_session_dynamic_range != 0L) {
                    ui.post { listener.onRecordedCodecChanged() }
                    return null
                }
                return retry?.let { build(wantedSpec, it) }
            }
            // a warning, not a state change: a start in progress reports its own outcome (#78)
            ui.post { listener.onWarning("The recorder could not be prepared") }
            return null
        }
        // the proxy's codec: H.264, or HEVC 10-bit on 10-bit surfaces, which an 8-bit encoder may
        // refuse or mis-colour (#199); none if that encoder doesn't take the proxy's size
        val proxyCodec = if (spec.proxy) Formats.proxyCodec(encoderList(), Build.VERSION.SDK_INT, proxyW(spec), proxyH(spec), spec.fps,
                pipeline.surfaces10) else null
        if (spec.proxy && proxyCodec == null && warnedFallbacks.add("proxy/$size")) {
            Log.w(TAG, "no proxy: no encoder here takes a 10-bit ${proxyW(spec)}x${proxyH(spec)} proxy")
            ui.post { listener.onWarning("No proxy with 10-bit clips on this phone: the clip records without one") }
        }
        if (spec.proxy && proxyCodec != null) {
            // the proxy on its own: if it can't be set up, the clip still records (#36)
            try {
                // outside the cache folder, which Android may empty while a long take runs (#108)
                val tmp = File(proxyDir(), "RM_next_" + System.currentTimeMillis() + "_proxy.mp4")
                s.proxyPieces += tmp
                val pmr = recorder(spec, true, null, tmp, 0, proxyCodec)
                s.pmr = pmr
                pmr.prepare()
                s.ptarget = pipeline.addTarget(pmr.surface, proxyW(spec), proxyH(spec), bt709 = true) ?: error("the video pipeline refused the proxy")
                s.ptarget?.setLapse(app.reelmark.camera.TakeKind.lapseIntervalNs(spec.captureRate, spec.fps), spec.fps)
                s.ptarget?.setPace(app.reelmark.camera.TakeKind.fractionalPace(spec.fps, spec.fractional))
            } catch (e: Exception) {
                Log.w(TAG, "proxy can't be prepared; recording without it", e)
                dropProxy(s)
            }
        }
        Log.i(TAG, "prepared $spec in ${SystemClock.uptimeMillis() - t0} ms, part limit ${s.limit / 1000} KB")
        return s
    }

    /** A VP9 take (#299): Reelmark's own WebM writer behind the pipeline, as MediaRecorder is for the
     *  other codecs; no proxy. */
    private fun buildWebm(s: Slot, t0: Long): Slot? {
        val spec = s.spec
        try {
            check(pipeline.isOk) { "no video pipeline" }
            val u = insertPending("RM_next_" + System.currentTimeMillis() + ".webm", FOLDER, "video/webm")
            s.uri = u
            val pfd = context.contentResolver.openFileDescriptor(u, "rw") ?: error("no file for the clip")
            s.pfd = pfd
            // no roll-over for WebM (no 4 GB limit): it stops, saved, near the free space (#393)
            var webmMax = maxOf(1_000_000L, freeBytes() - STORAGE_RESERVE)
            if (testMaxBytes > 0) webmMax = minOf(webmMax, testMaxBytes)
            val w = WebmWriter(pfd.fileDescriptor, spec.width, spec.height, spec.fps, spec.bitrate, spec.audio, spec.audioSource,
                    spec.channels, spec.audioBitrate, spec.mic, webmMax, { why -> h.post { if (recording?.webm != null) finish(why) } },
                    webmFailConfigureForTest.also { webmFailConfigureForTest = false }, webmFailWriteAtForTest, webmFailStopForTest)
            s.webm = w
            w.prepare()
            val surface = w.surface ?: error("no encoder surface")
            s.target = pipeline.addTarget(surface, spec.width, spec.height, false, bt709 = true) ?: error("the video pipeline refused the VP9 encoder")
            s.target?.setLapse(app.reelmark.camera.TakeKind.lapseIntervalNs(spec.captureRate, spec.fps), spec.fps)
            s.target?.setPace(app.reelmark.camera.TakeKind.fractionalPace(spec.fps, spec.fractional))
            if (spec.audio && !w.withSound) ui.post { listener.onWarning("No sound in VP9 clips here: the phone has no Opus encoder") }
        } catch (e: Exception) {
            Log.e(TAG, "WebM prepare failed: $spec", e)
            discard(s)
            ui.post { listener.onWarning("The VP9 recorder could not be prepared") }
            return null
        }
        if (spec.proxy && warnedFallbacks.add("proxy/webm"))
            ui.post { listener.onWarning("No proxy with VP9 clips") }
        Log.i(TAG, "prepared WebM $spec in ${SystemClock.uptimeMillis() - t0} ms")
        return s
    }

    /** A direct take's recorder: its own surface goes to the camera's session (no pipeline target,
     *  no proxy); the screen rebuilds the session with it while nothing records (#261). */
    private fun buildDirect(s: Slot, t0: Long): Slot? {
        val spec = s.spec
        try {
            if (buildDelayForTestMs > 0) SystemClock.sleep(buildDelayForTestMs)   // test hook (#368)
            if (directFailOnceForTest) {
                directFailOnceForTest = false
                error("direct_fail_once test hook (#370)")
            }
            val u = insertPending("RM_next_" + System.currentTimeMillis() + ".mp4", FOLDER)
            s.uri = u
            val pfd = context.contentResolver.openFileDescriptor(u, "rw") ?: error("no file for the clip")
            s.pfd = pfd
            val mr = recorder(spec, false, pfd, null, s.limit)
            mr.setOrientationHint(((spec.rotation % 360) + 360) % 360)
            s.mr = mr
            mr.prepare()
            val surface = mr.surface
            s.surface = surface
            ui.post { listener.onDirectSurface(surface) }
            lastDirectFailure = null
        } catch (e: Exception) {
            Log.e(TAG, "direct prepare failed: $spec", e)
            lastDirectFailure = e.message ?: e.javaClass.simpleName
            discard(s)
            ui.post { listener.onWarning("The recorder could not be prepared") }
            return null
        }
        if (spec.proxy && warnedFallbacks.add("proxy/direct"))
            ui.post { listener.onWarning("No proxy with clips straight from the camera") }
        Log.i(TAG, "prepared direct $spec in ${SystemClock.uptimeMillis() - t0} ms, part limit ${s.limit / 1000} KB")
        return s
    }

    private fun dropProxy(s: Slot) {
        pipeline.removeTarget(s.ptarget)
        s.ptarget = null
        s.pmr?.release()
        s.pmr = null
        deletePieces(s)
    }

    /** Where the proxy's pieces are written while recording: the app's own no-backup folder,
     *  which Android doesn't empty to free space (#108). */
    private fun proxyDir(): File {
        val d = File(context.noBackupFilesDir, "proxy")
        return if (d.isDirectory || d.mkdirs()) d else context.cacheDir
    }

    // ---- the proxy's own roll-over (#108) ----

    private fun prepareNextProxyPiece(m: MediaRecorder) {
        val s = recording ?: return
        if (s.pmr !== m || s.nextProxy != null)
            return
        val f = File(proxyDir(), "RM_next_" + System.currentTimeMillis() + "_" + (s.proxyPieces.size + 1) + "_proxy.mp4")
        try {
            s.nextProxy = f
            m.setNextOutputFile(f)
            Log.i(TAG, "next proxy piece ready (${s.proxyPieces.size + 1})")
        } catch (e: Exception) {
            Log.w(TAG, "can't prepare the next proxy piece", e)
            deleteTemp(f)
            s.nextProxy = null
        }
    }

    private fun proxyPieceStarted() {
        val s = recording ?: return
        val next = s.nextProxy ?: return
        s.proxyPieces += next
        s.nextProxy = null
        Log.i(TAG, "proxy piece ${s.proxyPieces.size} started")
    }

    /** The proxy recorder stopped at its limit without a next piece: the proxy covers the take up
     *  to here, and the person is told (#108). */
    private fun proxyCut() {
        val s = recording ?: return
        s.proxyCut = true
        ui.post { listener.onWarning("The proxy copy stopped here; the take itself goes on") }
    }

    /** The largest part this clip may make: below the MP4 limit and the free space (#28). */
    internal fun maxFileBytes(): Long {
        // never a uselessly small file on a nearly full phone
        var limit = maxOf(1_000_000L, minOf(MAX_FILE, freeBytes() - STORAGE_RESERVE))
        if (testMaxBytes > 0)
            limit = minOf(limit, testMaxBytes)   // debug test hook only
        return limit
    }

    private fun recorder(spec: Spec, proxy: Boolean, pfd: ParcelFileDescriptor?, file: File?, limit: Long,
                         proxyCodec: Formats.VideoCodec = Formats.VideoCodec.H264): MediaRecorder {
        // MediaRecorder(Context) is Android 12+; Android 11 has only the old constructor (#27, lint NewApi)
        val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else @Suppress("DEPRECATION") MediaRecorder()
        val audio = spec.audio && !proxy
        if (audio)
            mr.setAudioSource(spec.audioSource)
        mr.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        if (pfd != null) mr.setOutputFile(pfd.fileDescriptor) else mr.setOutputFile(file?.path)
        if (proxy) {
            if (proxyCodec == Formats.VideoCodec.HEVC10) {   // a 10-bit pipeline's proxy (#199)
                mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                mr.setVideoEncodingProfileLevel(Formats.HEVC_MAIN10, MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel41)
            } else {
                mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
            }
            mr.setVideoSize(proxyW(spec), proxyH(spec))
            mr.setVideoEncodingBitRate(Formats.proxyBitrate(spec.bitrate))
            // the proxy's own file rolls over too, so a long take's proxy never stops at 4 GB
            // (#108); the pieces are joined and cut per part of the take afterwards
            mr.setMaxFileSize(if (testProxyMaxBytes > 0) testProxyMaxBytes else MAX_FILE)
            // info arrives on this (the recorder's) thread: handled at once, never re-posted (#129)
            mr.setOnInfoListener { m, what, _ ->
                when (what) {
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING -> prepareNextProxyPiece(m)
                    MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED -> proxyPieceStarted()
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED -> proxyCut()
                }
            }
        } else {
            setVideoCodec(mr, spec)
            mr.setVideoSize(spec.width, spec.height)
            mr.setVideoEncodingBitRate(spec.bitrate)
            // each part stays below 4 GB / the free space; near the limit the take rolls over into
            // the next part (#82); only without room for one does it stop, and say so (#28)
            mr.setMaxFileSize(limit)
            // info arrives on this (the recorder's) thread: handled at once, so a stop queued
            // behind it always sees the part switch (#129)
            mr.setOnInfoListener { _, what, _ ->
                when (what) {
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_APPROACHING -> prepareNextPart()
                    MediaRecorder.MEDIA_RECORDER_INFO_NEXT_OUTPUT_FILE_STARTED -> partStarted()
                    MediaRecorder.MEDIA_RECORDER_INFO_MAX_FILESIZE_REACHED ->
                        finish(recording?.nextPartProblem ?: "The storage is nearly full: the take was saved and stopped")
                }
            }
            mr.setOnErrorListener { _, what, _ -> h.post { finish("Recording stopped: the recorder reported an error ($what)") } }
        }
        mr.setVideoFrameRate(spec.fps)
        // slow motion: more frames captured than played, stretched by the recorder (#162); a
        // timelapse's frames are picked and stamped by the pipeline, so the recorder takes them as
        // they come (0.5.2: the test phone's recorder kept every frame and squeezed them)
        mr.setCaptureRate(app.reelmark.camera.TakeKind.recorderCaptureRate(spec.captureRate, spec.fps))
        if (audio) {
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioChannels(spec.channels)
            mr.setAudioSamplingRate(spec.sampleRate)
            mr.setAudioEncodingBitRate(spec.audioBitrate)
            spec.mic?.let { mr.setPreferredDevice(it) }
        }
        val l = location
        if (l != null && !proxy)
            mr.setLocation(l.latitude.toFloat(), l.longitude.toFloat())
        mr.setOrientationHint(0)   // the pipeline already draws the picture upright
        return mr
    }

    private fun release(s: Slot?) {
        if (s == null) return
        pipeline.removeTarget(s.target)
        pipeline.removeTarget(s.ptarget)
        s.target = null
        s.ptarget = null
        s.mr?.release()
        s.webm?.release()
        s.webm = null
        s.pmr?.release()
        s.mr = null
        s.pmr = null
        closeQuietly(s.pfd)
        s.pfd = null
    }

    private fun discard(s: Slot?) {
        if (s == null) return
        release(s)
        deleteFile(s.uri)
        dropNextPart(s)
        deletePieces(s)
    }

    private fun deleteFile(uri: Uri?) {
        try {
            if (uri != null) context.contentResolver.delete(uri, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "delete failed", e)
        }
    }

    private fun publish(uri: Uri, name: String?, ext: String = "mp4") {
        try {
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.IS_PENDING, 0)
                if (name != null) put(MediaStore.Video.Media.DISPLAY_NAME, "$name.$ext")   // a VP9 take is .webm (#299)
            }
            context.contentResolver.update(uri, cv, null, null)
        } catch (e: Exception) {
            Log.w(TAG, "publish failed", e)
        }
    }

    /** The proxies of a take: one per part of the take (name_proxy, name_p2_proxy, ...), so none
     *  can pass the 4 GB MP4 limit (#108). Each holds the proxy picture for its part's stretch of
     *  the take (from the key frame at or before it, so it starts cleanly) and that part's sound,
     *  placed by the parts' full durations, so sound and picture stay together across roll-overs
     *  (#107). The proxy recorder's own pieces are joined on the same timeline. A part that can't
     *  be read is skipped, not the whole proxy (#111). */
    private fun makeProxies(spec: Spec, parts: List<Uri>, pieces: List<File>, name: String?) {
        val t0 = SystemClock.uptimeMillis()
        val base = name ?: "RM_${System.currentTimeMillis()}"
        val dur = LongArray(parts.size) { partDurationUs(parts[it]) }
        val start = partStarts(dur)
        // the take's picture starts this far into the first part (its sound usually starts first)
        val mainVideoStart = firstVideoTimeUs(parts[0])
        // the proxy pieces on the take's timeline
        val pieceStart = LongArray(pieces.size)
        var proxyStart = 0L
        val syncTimes = ArrayList<Long>()   // take times of the proxy's key frames
        var proxyFormat: MediaFormat? = null
        var t = 0L
        for ((j, piece) in pieces.withIndex()) {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(piece.path)
                val v = track(ex, "video/")
                if (v < 0) continue
                if (proxyFormat == null) proxyFormat = ex.getTrackFormat(v)
                ex.selectTrack(v)
                if (j == 0) proxyStart = maxOf(0L, ex.sampleTime)
                pieceStart[j] = t
                var last = 0L
                while (ex.sampleTime >= 0) {
                    val st = ex.sampleTime
                    last = st
                    if (ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                        syncTimes += takeTime(mainVideoStart, pieceStart[j], st, if (j == 0) proxyStart else 0)
                    ex.advance()
                }
                val f = ex.getTrackFormat(v)
                val d = if (f.containsKey(MediaFormat.KEY_DURATION)) f.getLong(MediaFormat.KEY_DURATION) else last
                t += maxOf(d, last - if (j == 0) proxyStart else 0)
            } catch (e: Exception) {
                Log.w(TAG, "proxy piece ${j + 1} can't be read", e)
            } finally {
                ex.release()
            }
        }
        val format = proxyFormat
        if (format == null) {
            Log.w(TAG, "no proxy picture: no proxy made")
            return
        }
        var made = 0
        for (i in parts.indices) {
            if (dur[i] < 0) {
                Log.w(TAG, "part ${i + 1} can't be read: no proxy for it")
                continue
            }
            val from = start[i] + if (i == 0) mainVideoStart else 0
            val to = start[i] + dur[i]
            // segment 0 keeps the first part's own timeline; later ones begin at a key frame
            val key = if (i == 0) Long.MIN_VALUE else lastAtOrBefore(syncTimes, from)
            if (i > 0 && key == Long.MIN_VALUE)
                continue   // the proxy picture ended before this part (proxy cut)
            val timeBase = if (i == 0) 0 else key
            if (makeProxyPart(spec, parts[i], partName(base, i + 1) + "_proxy.mp4", format, pieces, pieceStart,
                            proxyStart, mainVideoStart, key, to, timeBase, start[i] - timeBase))
                made++
        }
        Log.i(TAG, "proxy: $made file(s) for ${parts.size} part(s) from ${pieces.size} piece(s) in ${SystemClock.uptimeMillis() - t0} ms")
    }

    /** One proxy file: proxy picture with take times in [from, to) written at (time - timeBase),
     *  and the part's sound moved by [audioShiftUs]. */
    /** A part's sound, written into the proxy beside its pictures (#26). */
private inner class AudioFeed(part: Uri, private val mux: MediaMuxer, private val out: Int, private val shiftUs: Long) {
        private val ex = MediaExtractor()
        private val buf = ByteBuffer.allocate(1 shl 20)
        private val info = MediaCodec.BufferInfo()
        private var done = true
        private var last = -1L

        init {
            try {
                ex.setDataSource(context, part, null)
                val t = track(ex, "audio/")
                if (t >= 0) {
                    ex.selectTrack(t)
                    done = false
                }
            } catch (e: Exception) {
                Log.w(TAG, "proxy sound unreadable: $e")
            }
        }

        /** Writes the sound due by [videoUs]. */
        fun upTo(videoUs: Long) {
            while (!done) {
                val t = maxOf(0L, ex.sampleTime + shiftUs)
                if (ex.sampleTime < 0) { done = true; return }
                if (!audioFirst(t, videoUs)) return
                writeOne(t)
            }
        }

        /** Writes what is left. */
        fun rest() {
            while (!done) {
                if (ex.sampleTime < 0) { done = true; return }
                writeOne(maxOf(0L, ex.sampleTime + shiftUs))
            }
        }

        private fun writeOne(t: Long) {
            val n = ex.readSampleData(buf, 0)
            if (n < 0) { done = true; return }
            if (t > last) {
                val sync = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, n, t, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mux.writeSampleData(out, buf, info)
                last = t
            }
            ex.advance()
        }

        private var released = false

        /** Lets the extractor go; once, whether the proxy was made or failed (#451). */
        fun release() {
            if (released) return
            released = true
            try { ex.release() } catch (_: Exception) { }
            if (net.sourceforge.opencamera.BuildConfig.DEBUG) Log.i(TAG, "proxy sound extractor released (#451)")
        }
    }

    private fun makeProxyPart(spec: Spec, part: Uri, proxyName: String, proxyFormat: MediaFormat, pieces: List<File>,
                              pieceStart: LongArray, proxyStart: Long, mainVideoStart: Long, from: Long, to: Long,
                              timeBase: Long, audioShiftUs: Long): Boolean {
        val cr = context.contentResolver
        var dst: Uri? = null
        var out: ParcelFileDescriptor? = null
        var mux: MediaMuxer? = null
        var feed: AudioFeed? = null   // let go in finally, also when the proxy fails (#451)
        var ok = false
        try {
            val audioFormat = if (spec.audio) withExtractor(part) { a -> track(a, "audio/").takeIf { it >= 0 }?.let { a.getTrackFormat(it) } } else null
            val d = insertPending(proxyName, "$FOLDER/Proxy")
            dst = d
            val o = cr.openFileDescriptor(d, "rw") ?: error("no file for the proxy")
            out = o
            val m = MediaMuxer(o.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            mux = m
            val vOut = m.addTrack(proxyFormat)
            val aOut = audioFormat?.let { m.addTrack(it) } ?: -1
            m.start()
            val buf = ByteBuffer.allocate(4 shl 20)
            val info = MediaCodec.BufferInfo()
            var frames = 0
            var lastWritten = -1L
            // the sound goes in beside the pictures, in time order (#26: it went in after all the
            // pictures, so a player streaming the proxy waited for the end of the file for its sound)
            feed = if (aOut >= 0) AudioFeed(part, m, aOut, audioShiftUs) else null
            if (testProxyPartFail) error("test hook (#451): the proxy fails with its sound open")
            for ((j, piece) in pieces.withIndex()) {
                val ex = MediaExtractor()
                try {
                    ex.setDataSource(piece.path)
                    val v = track(ex, "video/")
                    if (v < 0) continue
                    ex.selectTrack(v)
                    val first = if (j == 0) proxyStart else 0
                    if (from != Long.MIN_VALUE) {
                        val local = from - mainVideoStart - pieceStart[j] + first
                        if (local > 0)
                            ex.seekTo(local, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    }
                    var past = false
                    while (true) {
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) break
                        val tt = takeTime(mainVideoStart, pieceStart[j], ex.sampleTime, first)
                        if (tt >= to) {
                            past = true
                            break
                        }
                        if (from == Long.MIN_VALUE || tt >= from) {
                            val w = maxOf(0L, tt - timeBase)
                            if (w > lastWritten) {
                                val sync = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                                feed?.upTo(w)   // the sound due by this picture first (#26)
                                info.set(0, sz, w, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                                m.writeSampleData(vOut, buf, info)
                                lastWritten = w
                                frames++
                            }
                        }
                        ex.advance()
                    }
                    if (past) break
                } finally {
                    ex.release()
                }
            }
            check(frames > 0) { "no proxy picture for $proxyName" }
            feed?.rest()
            feed?.release()
            feed = null
            m.stop()
            if (testProxyDelayMs > 0) {   // test hook (#244): time to delete the clip in Media meanwhile
                Log.i(TAG, "proxy $proxyName held ${testProxyDelayMs} ms before it is published (test)")
                SystemClock.sleep(testProxyDelayMs)
            }
            // the clip may have been deleted in Media while its proxy was made (Media can't see a
            // pending proxy): then the proxy goes too, never published without its clip (#244)
            if (!stillThere(part)) {
                Log.i(TAG, "proxy $proxyName dropped: its clip was deleted while it was made (#244)")
                return false   // (finally deletes the pending entry)
            }
            cr.update(d, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            ok = true
            Log.i(TAG, "proxy $proxyName: $frames frames, sound moved ${audioShiftUs / 1000} ms")
        } catch (e: Exception) {
            Log.e(TAG, "proxy $proxyName failed", e)
        } finally {
            feed?.release()
            try {
                mux?.release()
            } catch (_: RuntimeException) {
                // already released
            }
            closeQuietly(out)
            if (!ok && dst != null) {
                try {
                    cr.delete(dst, null, null)
                } catch (_: Exception) {
                    // nothing to remove
                }
            }
        }
        return ok
    }

    /** Whether the clip (part) [uri] is still in MediaStore (#244); true if that can't be told. */
    private fun stillThere(uri: Uri): Boolean = try {
        context.contentResolver.query(uri, arrayOf(MediaStore.Video.Media._ID), null, null, null)?.use { it.moveToFirst() } ?: true
    } catch (e: Exception) {
        true
    }

    /** Runs [use] on an extractor opened on [part], always released afterwards. */
    private fun <R> withExtractor(part: Uri, use: (MediaExtractor) -> R): R {
        val ex = MediaExtractor()
        try {
            (context.contentResolver.openFileDescriptor(part, "r") ?: error("can't open $part")).use { ex.setDataSource(it.fileDescriptor) }
            return use(ex)
        } finally {
            ex.release()
        }
    }

    /** A part's length (its picture's duration; its sound's if it has no picture), -1 if the
     *  file can't be read. */
    private fun partDurationUs(part: Uri): Long = try {
        withExtractor(part) { ex ->
            var best = -1L
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME)
                if (!f.containsKey(MediaFormat.KEY_DURATION) || mime == null)
                    continue
                val d = f.getLong(MediaFormat.KEY_DURATION)
                if (mime.startsWith("video/"))
                    return@withExtractor d
                best = maxOf(best, d)
            }
            best
        }
    } catch (e: Exception) {
        Log.w(TAG, "part can't be read: $part", e)
        -1
    }

    private fun firstVideoTimeUs(part: Uri): Long = try {
        withExtractor(part) { ex ->
            val v = track(ex, "video/")
            if (v < 0) 0L else {
                ex.selectTrack(v)
                maxOf(0L, ex.sampleTime)
            }
        }
    } catch (e: Exception) {
        0
    }

    companion object {
        private const val TAG = "ClipRecorder"
        const val FOLDER = "Reelmark"

        /** MP4 files can't pass 4 GB: each part stays just below it (#28, #82). */
        internal const val MAX_FILE = 4_000_000_000L - 64_000_000L
        /** Free space always left on the phone: recording stops before going under it (#28). */
        const val STORAGE_RESERVE = 200_000_000L
        /** Proxy temp files left by an earlier run that ended without cleaning up (process
         *  killed). A file still being written is younger than this, so it is never touched. */
        internal const val STALE_TEMP_MS = 10 * 60_000L

        /** Debug test hooks: a small file limit (0 = off), a pretend amount of free space (-1 =
         *  off), a start that fails, a proxy that fails to start, a small size limit for the
         *  proxy's pieces (0 = off, #108), and a first attempt at the next part that fails (#130). */
        @Volatile var testMaxBytes = 0L

        /** Debug test hook (vp9_fail_configure, #392): the next VP9 encoder's set-up fails. */
        @Volatile var webmFailConfigureForTest = false

        /** Debug test hook (webm_fail_write, #400): the WebM take's Nth write fails (0: none). */
        @Volatile var webmFailWriteAtForTest = 0

        /** Debug test hook (webm_fail_stop, #428): the WebM muxer's end fails (its file closed under it). */
        @Volatile var webmFailStopForTest = false
        @Volatile var testFreeBytes = -1L
        @Volatile var testFailStart = false
        @Volatile var testFailProxyStart = false
        @Volatile var testProxyMaxBytes = 0L
        @Volatile var testFailNextPart = false
        /** Test hook (proxy_delay_ms, #244): each proxy file waits this long before it is published. */
        @Volatile var testProxyDelayMs = 0L
        /** Debug test hook (#471): what an HLG take derives is converted even on an SDR session, so
         *  the emulator (which has no HLG) runs the conversion path. */
        @Volatile var forceHlgDerivedForTest = false

        /** The conversion an HLG take's proxy and stills get now (#471): from the session's dynamic
         *  range, or the test hook. */
        fun derivedConvertNow(codec: Formats.VideoCodec?): app.reelmark.camera.colour.ColourPlan.Convert =
                app.reelmark.camera.TakeKind.derivedConvert(if (forceHlgDerivedForTest) null else codec,
                        if (forceHlgDerivedForTest) app.reelmark.camera.TakeKind.RANGE_HLG10
                        else net.sourceforge.opencamera.cameracontroller.CameraController2.last_session_dynamic_range)

        /** Debug test hook (#451): making a proxy file fails just after its sound is opened. */
        @Volatile var testProxyPartFail = false

        /** Whether a take must stop (or get no next part) for want of space (#241): the [reserve]
         *  must stay free, and so must the bytes of the proxy pieces recorded so far
         *  ([pendingProxyBytes]), since the proxy is written out as new files after the stop.
         *  Pure; unit-tested. */
        fun storageFull(freeBytes: Long, pendingProxyBytes: Long, reserve: Long = STORAGE_RESERVE): Boolean =
                freeBytes < reserve + pendingProxyBytes

        /** Proxy bytes still to be written out by takes that have ended (#256): one count for the
         *  whole app, as a write-out outlives its screen. */
        private val queuedProxyBytes = java.util.concurrent.atomic.AtomicLong(0)

        /** All proxy bytes the storage must still take: the write-outs queued by ended takes
         *  ([queued]) and the take now recording ([current]) (#241, #256). Pure; unit-tested. */
        fun pendingProxyBytes(queued: Long, current: Long): Long = queued + current

        /** The bytes a time-left readout may count on (#252): what the storage guard lets a take
         *  use, the free space less the reserve and less the proxy bytes still to be written.
         *  Pure; unit-tested. */
        fun usableBytes(freeBytes: Long, pendingProxyBytes: Long, reserve: Long = STORAGE_RESERVE): Long =
                maxOf(0L, freeBytes - reserve - pendingProxyBytes)

        /** The bytes of [s]'s proxy pieces so far (the one being recorded included). */
        private fun pendingProxyBytes(s: Slot): Long = s.proxyPieces.sumOf { it.length() }

        /** Free bytes where clips are saved (or the debug test value). */
        fun freeBytes(): Long {
            if (testFreeBytes >= 0)
                return testFreeBytes
            return try {
                StatFs(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES).path).availableBytes
            } catch (e: RuntimeException) {
                Long.MAX_VALUE
            }
        }

        @Volatile private var encoders: List<MediaCodecInfo>? = null
        private val warnedFallbacks = java.util.Collections.synchronizedSet(HashSet<String>())

        /** Debug test hook (direct_fail_once): the next direct prepare fails (#370). */
        @Volatile var directFailOnceForTest = false

        /** Debug test hook (build_delay_ms): each direct build waits this long after the old slot is
         *  thrown away (#368). */
        @Volatile var buildDelayForTestMs = 0L

        /** The GPU refused an HLG-tagged surface: HLG falls back at once from then on, and the
         *  person is told once, not at every prepare (#187). */
        @Volatile var hlgSurfaceRefused = false

        /** Debug test hooks (hlg_prepare_fail, #206): the recorder takes HLG, and its first
         *  prepare fails for a reason other than the HLG surface. */
        @Volatile var forceHlgForTest = false
        @Volatile var hlgPrepareFailOnceForTest = false
        private val codecLock = Any()

        /** Read the phone's encoder list once, on a background thread at start-up (#87). Only one
         *  thread ever builds it; the build's thread is logged (#115). */
        fun warmCodecs(): List<MediaCodecInfo> = synchronized(codecLock) {
            encoders ?: run {
                val t0 = SystemClock.uptimeMillis()
                MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.filter { it.isEncoder }.also {
                    encoders = it
                    Log.i(TAG, "codec list built on thread '${Thread.currentThread().name}' in ${SystemClock.uptimeMillis() - t0} ms")
                }
            }
        }

        @Volatile private var encoderCache: List<Formats.Encoder>? = null

        /** The encoder list if already built, else null: never builds it (the UI thread asks this,
         *  the rm-codecs thread builds it at start, #217). */
        fun encoderListOrNull(): List<Formats.Encoder>? = encoderCache

        /** The phone's encoders as plain values, for [Formats] (Settings, Camera info, and the
         *  recorder's codec choice): sizes, profiles and the frame rate each takes per size (#169). */
        fun encoderList(): List<Formats.Encoder> = encoderCache ?: buildEncoderList()

        private fun buildEncoderList(): List<Formats.Encoder> = SystemClock.uptimeMillis().let { t0 -> warmCodecs().flatMap { info ->
            info.supportedTypes.mapNotNull { t ->
                try {
                    val caps = info.getCapabilitiesForType(t)
                    val v = caps.videoCapabilities
                    // the rate it takes at w x h in the clip's own orientation; 0 = not that
                    // size. Android already widens the ranges of an encoder that can swap
                    // width and height, so a swapped lookup would accept a size it refuses (#188)
                    Formats.Encoder(t, caps.profileLevels.map { it.profile }.toIntArray(),
                            v?.supportedWidths?.upper ?: 0, v?.supportedHeights?.upper ?: 0) { w, h ->
                        try {
                            v?.getSupportedFrameRatesFor(w, h)?.upper ?: 0.0
                        } catch (_: IllegalArgumentException) {
                            0.0
                        }
                    }
                } catch (_: RuntimeException) {
                    null
                }
            }
        }.also {
            encoderCache = it
            // where the list was built: rm-codecs at start, never the UI thread (#217, #228)
            Log.i(TAG, "encoder list built on thread '${Thread.currentThread().name}' in ${SystemClock.uptimeMillis() - t0} ms (#228)")
        } }

        /** What a spec really records: its codec if this phone can (size, frame rate, profile, and
         *  for HLG the session, the camera's HLG profile and the GPU's HLG tagging), else H.264.
         *  The same rules as the Settings list (Formats.choose, #169). */
        /** A take's recorded time: from [start] to [now] (or to [pausedAt] while paused, -1 when not)
         *  less [pausedTotal] (0.5.1). Pure; unit-tested. */
        fun recordedMs(start: Long, now: Long, pausedTotal: Long, pausedAt: Long): Long =
                ((if (pausedAt >= 0) pausedAt else now) - start - pausedTotal).coerceAtLeast(0)

        internal fun codecFor(s: Spec, hlgSurface: Boolean, tenBitSurfaces: Boolean): Formats.VideoCodec? =
                Formats.choose(s.codec, encoderList(), Build.VERSION.SDK_INT, s.width, s.height, s.fps, hlgLens(s), hlgSurface,
                        tenBitSurfaces, pipelineTenBit = tenBitSurfaces)   // 10-bit surfaces: 10-bit codecs only (#199)

        /** What a direct take of [s] records (0.5.2): the lens's own 10-bit and HLG10 output and the
         *  encoders decide, not the GPU. */
        internal fun directCodec(s: Spec): Formats.VideoCodec? =
                Formats.chooseDirect(s.codec, encoderList(), Build.VERSION.SDK_INT, s.width, s.height, encoderFps(s), s.hlgCamera, s.tenBitCamera)

        private fun whyDirect(s: Spec, c: Formats.VideoCodec) =
                Formats.whyDirect(c, encoderList(), Build.VERSION.SDK_INT, s.width, s.height, encoderFps(s), s.hlgCamera, s.tenBitCamera)

        /** The rate the encoder is really fed: slow motion's capture rate, not its playback rate (#346). */
        private fun encoderFps(s: Spec) = app.reelmark.camera.TakeKind.encoderFps(s.fps, s.captureRate)

        private fun hlgLens(s: Spec) = s.codec == Formats.VideoCodec.HDR_HLG &&
                net.sourceforge.opencamera.cameracontroller.CameraController2.last_session_dynamic_range == 2L && hlgProfile(s.cameraId) != null

        /** Encoder, profile and (HDR) the camera's HDR recording profile for [s]. */
        @android.annotation.SuppressLint("NewApi")   // each newer call is behind its SDK check in codecFor
        private fun setVideoCodec(mr: MediaRecorder, s: Spec) {
            when (s.chosen ?: Formats.VideoCodec.H264) {
                Formats.VideoCodec.H264 -> mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                // VP9 takes go through WebmWriter, never MediaRecorder (#299); a stray one is H.264
                Formats.VideoCodec.VP9 -> mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                Formats.VideoCodec.HEVC -> mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                Formats.VideoCodec.HEVC10 -> {
                    mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                    mr.setVideoEncodingProfileLevel(Formats.HEVC_MAIN10, MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel51)
                }
                Formats.VideoCodec.AV1 -> mr.setVideoEncoder(MediaRecorder.VideoEncoder.AV1)
                Formats.VideoCodec.HDR_HLG -> {
                    // the camera's own HLG recording profile sets 10 bits and the HLG metadata
                    // (MediaRecorder.setVideoProfile, Android 13+); size, rate and bitrate follow.
                    // The hlg_refused test hook (#187) has no such profile on the emulator: an
                    // H.264 recorder stands in, so the refusal comes from the HLG target itself
                    if (FramePipeline.hlgRefusedForTest || forceHlgForTest) {
                        mr.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
                        return
                    }
                    val p = hlgProfile(s.cameraId)
                    when {
                        p != null -> mr.setVideoProfile(p)
                        // a direct take (0.5.2): the camera itself writes HLG10 pictures into the
                        // encoder's surface, and their HLG / BT.2020 data space reaches the encoder
                        // with each frame; HEVC Main 10 records them as they are
                        s.direct -> {
                            mr.setVideoEncoder(MediaRecorder.VideoEncoder.HEVC)
                            mr.setVideoEncodingProfileLevel(Formats.HEVC_MAIN10, MediaCodecInfo.CodecProfileLevel.HEVCMainTierLevel51)
                        }
                        else -> error("this camera has no HLG recording profile")
                    }
                }
            }
        }

        /** The camera's HLG 10-bit video recording profile, if it lists one (Android 13+). */
        @android.annotation.SuppressLint("NewApi")
        fun hlgProfile(cameraId: String): android.media.EncoderProfiles.VideoProfile? {
            if (Build.VERSION.SDK_INT < Formats.SDK_HDR_PROFILE || cameraId.isEmpty()) return null
            return try {
                android.media.CamcorderProfile.getAll(cameraId, android.media.CamcorderProfile.QUALITY_HIGH)?.videoProfiles
                        ?.firstOrNull { it.hdrFormat == android.media.EncoderProfiles.VideoProfile.HDR_HLG }
            } catch (_: RuntimeException) {
                null
            }
        }

        internal fun moved(a: Location?, b: Location?): Boolean {
            if (a == null || b == null)
                return a !== b
            val acc = maxOf(if (a.hasAccuracy()) a.accuracy else 0f, if (b.hasAccuracy()) b.accuracy else 0f)
            return movedFar(a.distanceTo(b), acc)
        }

        /** The one rule for 'the phone has moved' (#62, #128, #138): more than 100 m, and more
         *  than the fixes' own uncertainty, so fixes wobbling around one place never rebuild the
         *  prepared clip. Plain Kotlin, unit-tested. */
        fun movedFar(distanceM: Float, accuracyM: Float) = distanceM > maxOf(100f, accuracyM)

        /** More than 10 % apart (#96). */
        internal fun limitChanged(was: Long, now: Long) = abs(now - was) > was / 10

        /** The proxy file name of the clip (or part) [clipName]: "RM_x.mp4" has "RM_x_proxy.mp4",
         *  "RM_x_p2.mp4" has "RM_x_p2_proxy.mp4" (as makeProxyPart names them). Exact, so deleting
         *  one part in Media never takes another part's proxy (#239). Pure; unit-tested. */
        fun proxyNameOf(clipName: String): String = clipName.substringBeforeLast('.', clipName) + "_proxy.mp4"

        /** "name", then "name_p2", "name_p3" for the following parts of a long take. */
        internal fun partName(name: String?, part: Int): String? = name?.let { if (part <= 1) it else "${it}_p$part" }

        private val swept = AtomicBoolean()

        /** The stale-temp sweep runs once per process, at the first recorder: leftovers can only
         *  come from a process that ended earlier. A recorder made later (a rebuilt screen) never
         *  sweeps, so it can't delete the older pieces of a long take another recorder of this
         *  process is still finishing (#148). Returns how many files went. */
        internal fun sweepOnce(dirs: List<File?>, nowMs: Long): Int =
                if (swept.getAndSet(true)) 0 else dirs.sumOf { deleteStaleTemps(it, nowMs) }

        /** For tests: as if no sweep had run in this process. */
        internal fun resetSweepForTests() = swept.set(false)

        /** Deletes stale RM_next_*_proxy.mp4 files from [dir]. */
        internal fun deleteStaleTemps(dir: File?, nowMs: Long): Int =
                dir?.listFiles { _, n -> n.startsWith("RM_next_") && n.endsWith("_proxy.mp4") }
                        ?.count { nowMs - it.lastModified() > STALE_TEMP_MS && it.delete() } ?: 0

        private fun deleteTemp(tmp: File?) {
            if (tmp != null && tmp.exists() && !tmp.delete())
                Log.w(TAG, "temp proxy not deleted")
        }

        private fun deletePieces(s: Slot) {
            s.proxyPieces.forEach(::deleteTemp)
            s.proxyPieces.clear()
            deleteTemp(s.nextProxy)
            s.nextProxy = null
        }

        private fun closeQuietly(pfd: ParcelFileDescriptor?) {
            try {
                pfd?.close()
            } catch (_: Exception) {
                // already closed
            }
        }

        private fun even16(v: Int) = maxOf(16, v / 16 * 16)

        /** Proxy size: half the clip's width, both sides multiples of 16 (encoders need it, #36). */
        internal fun proxyW(s: Spec) = even16(s.width / 2)

        internal fun proxyH(s: Spec) = maxOf(16, (proxyW(s) * s.height.toDouble() / s.width / 16).roundToInt() * 16)

        /** Where each part of a take starts on the take's timeline: the full durations of the
         *  parts before it added up (#107). Plain Kotlin, unit-tested. Unknown durations (< 0)
         *  count as 0. */
        internal fun partStarts(durationsUs: LongArray): LongArray {
            var t = 0L
            return LongArray(durationsUs.size) { i -> t.also { t += maxOf(0L, durationsUs[i]) } }
        }

        internal fun takeTime(mainVideoStart: Long, pieceStart: Long, sampleUs: Long, firstSampleUs: Long) =
                mainVideoStart + pieceStart + sampleUs - firstSampleUs

        /** The largest value at or before [t] in an ascending list, or Long.MIN_VALUE. */
        internal fun lastAtOrBefore(ascending: List<Long>, t: Long): Long = ascending.lastOrNull { it <= t } ?: Long.MIN_VALUE

        private fun track(ex: MediaExtractor, prefix: String): Int =
                (0 until ex.trackCount).firstOrNull { ex.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true } ?: -1

        /** In which order two tracks' samples go into a file so they lie side by side (#26): the
         *  sound sample at [audioUs] goes before the picture at [videoUs] when it is due by then.
         *  Pure; unit-tested. */
        fun audioFirst(audioUs: Long, videoUs: Long): Boolean = audioUs <= videoUs

        /** The order two tracks' sample times end up in, written by [audioFirst] (unit tests). */
        fun interleaved(videoUs: List<Long>, audioUs: List<Long>): List<Pair<Boolean, Long>> {
            val out = ArrayList<Pair<Boolean, Long>>()
            var a = 0
            for (v in videoUs) {
                while (a < audioUs.size && audioFirst(audioUs[a], v)) out += true to audioUs[a++]
                out += false to v
            }
            while (a < audioUs.size) out += true to audioUs[a++]
            return out
        }

        /** Copy one track, every sample moved by [shiftUs]; returns the last written time. */
        private fun copy(ex: MediaExtractor, input: Int, mux: MediaMuxer, out: Int, shiftUs: Long): Long {
            ex.selectTrack(input)
            val buf = ByteBuffer.allocate(4 shl 20)
            val info = MediaCodec.BufferInfo()
            var last = shiftUs
            while (true) {
                val n = ex.readSampleData(buf, 0)
                if (n < 0) break
                last = maxOf(0L, ex.sampleTime + shiftUs)
                // the extractor's sync flag, as the muxer's key-frame flag
                val sync = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, n, last, if (sync) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                mux.writeSampleData(out, buf, info)
                ex.advance()
            }
            ex.unselectTrack(input)
            return last
        }
    }
}
