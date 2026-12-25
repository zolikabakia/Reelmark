package app.reelmark.camera.rec

import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLExt
import android.opengl.EGLSurface
import android.opengl.GLES11Ext
import android.opengl.GLES20
import android.opengl.GLES30
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Lut
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** Reelmark's recording pipeline. The camera always sends frames to [inputSurface] (it is part of
 *  every camera session), so a recording never has to rebuild the session: starting one only
 *  switches a prepared encoder target on.
 *
 *  Each frame is drawn on the GPU into every active target with its own texture mapping, which
 *  turns the picture upright, crops it to the clip's shape (16:9 or 9:16) and mirrors or flips it,
 *  so the clip matches what the preview shows. Targets can also take the colour pipeline (RM Log
 *  conversion and a 3D LUT, [setColour]); without it a frame costs one texture update and a plain
 *  draw per active target, as before. All GL work runs on this class's own thread ("rm-gl").
 *
 *  [tenBit]: the GL surfaces are 10 bits per channel where the GPU offers it (10-bit and HDR
 *  clips), so the LUT's arithmetic reaches the encoder without rounding to 8 bits.
 */
class FramePipeline(private val tenBit: Boolean = false) : SurfaceTexture.OnFrameAvailableListener {
    /** Somewhere frames go: an encoder's input surface (or the LUT preview) at a fixed size. */
    class Target internal constructor(internal val surface: Surface, val width: Int, val height: Int) {
        internal var egl: EGLSurface = EGL14.EGL_NO_SURFACE
        @Volatile internal var tex = floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f)
        @Volatile internal var active = false
        /** This target gets the colour pipeline's LUT (else only its conversion, if any). */
        @Volatile var applyLut = false
        /** This target gets the colour pipeline at all (the LUT preview and clip targets do). */
        @Volatile var colour = false
        /** A conversion of its own instead of the pipeline's (1.1.8, #471: an HLG take's proxy is
         *  converted to Rec.709 SDR); null: the pipeline's, with [colour]. */
        @Volatile var convertOverride: ColourPlan.Convert? = null
        /** Frames that really reached the encoder (#131). */
        @Volatile var frames = 0L
            internal set
        @Volatile internal var onFirstFrame: (() -> Unit)? = null
        internal var eglErrorLogged = false   // GL thread only
        /** The presentation time of the first frame this target got (0 before it), on the monotonic
         *  clock: a take's time zero for track mode (#297). */
        @Volatile var firstStampNs = 0L
            internal set
        /** The last frames' stamps, for track mode's frame numbers (#381); not counted while the
         *  take is paused ([counting] off: the recorder drops those frames). */
        val ring = app.reelmark.camera.TrackRules.FrameRing(512)
        @Volatile var counting = true
        /** During a long exposure this target shows the stack instead of the live picture (#273). */
        @Volatile var showStack = false

        /** Which camera frames this target draws and their stamps (StampRule, unit-tested). */
        internal val rule = StampRule()

        /** A timelapse (0.5.2): one camera frame every [lapseNs] is drawn (0 = every frame). */
        val lapseNs get() = rule.lapseNs

        /** No frames drawn: a paused timelapse (its clock held), or a paused WebM take, whose encoder
         *  must not get frames that are then thrown away (#397). */
        var held
            get() = rule.held
            set(v) { rule.held = v }

        fun setLapse(intervalNs: Long, fps: Int) = rule.setLapse(intervalNs, fps)

        /** The pause ends now (#440): see StampRule.release. */
        fun release(monoNs: Long, bootNs: Long) = rule.release(monoNs, bootNs)

        /** A fractional rate (#299): about one frame per [intervalNs] kept and stamped that far apart. */
        fun setPace(intervalNs: Long) = rule.setPace(intervalNs)

        /** The presentation time for the camera frame at [ts], or -1 when this target skips it. */
        internal fun stamp(ts: Long): Long = rule.stamp(ts)
    }

    /** Which camera frames a target draws and the presentation time of each (pure; unit-tested):
     *  every frame at its own time; a timelapse one every [lapseNs], stamped a frame apart; a
     *  fractional rate about one per pace interval, stamped on its grid (#299, #394). While [held]
     *  nothing is drawn (1.1.1, #397: a paused WebM take's encoder got frames that were dropped after
     *  encoding, so the frames after the resume referred to missing ones). */
    class StampRule {
        companion object {
            /** How near the resume a frame's stamp must be for the resume gate to apply (#458). */
            const val RESUME_GATE_NS = 2_000_000_000L
        }

        @Volatile var lapseNs = 0L
            private set
        @Volatile private var stepNs = 0L
        @Volatile private var paceNs = 0L
        @Volatile var held = false
        private var due = -1L      // GL thread
        private var last = -1L     // GL thread
        /** When the take went on after a pause, on the monotonic clock (frames come here moved to
         *  it); -1 for none (1.1.4, #440). */
        @Volatile private var resumeMono = -1L

        /** The pause ends at [monoNs] ([bootNs], the boot clock's, is no longer used: the frames
         *  reach the rule on the monotonic clock, and judging by the nearer clock misfired by a frame
         *  or two, #458): frames exposed before it are left out and the first kept frame is stamped
         *  no earlier, so the key frame asked for at the resume isn't stamped inside the pause and
         *  dropped (#440). */
        @Suppress("UNUSED_PARAMETER")
        fun release(monoNs: Long, bootNs: Long) {
            resumeMono = monoNs
            held = false
        }

        /** The resume time for a frame at [ts], or -1 (1.1.6, #458): only when the frame is within
         *  [RESUME_GATE_NS] of it. A camera whose stamps stay on a clock of its own (never near the
         *  monotonic one) would else have every frame after the first pause left out, the picture
         *  frozen; such a gate is dropped and the frame kept. */
        private fun resumeAt(ts: Long): Long {
            val r = resumeMono
            if (r < 0) return -1L
            if (kotlin.math.abs(ts - r) > RESUME_GATE_NS) {
                resumeMono = -1L
                return -1L
            }
            return r
        }

        fun setLapse(intervalNs: Long, fps: Int) {
            stepNs = 1_000_000_000L / maxOf(1, fps)
            lapseNs = intervalNs
        }

        fun setPace(intervalNs: Long) {
            paceNs = intervalNs
        }

        fun stamp(ts: Long): Long {
            if (held) {
                due = -1L   // after the pause, the next frame is kept at once (a timelapse, a pace)
                return -1L
            }
            val r = resumeAt(ts)
            if (r >= 0) {
                if (ts < r) return -1L   // exposed before the resume: still the pause's (#440)
                resumeMono = -1L
            }
            if (lapseNs <= 0L && paceNs > 0L) {
                // a frame arriving up to half an interval early still counts: camera jitter never drops
                // one; after a gap (a pause, a stall) the stamps take the real time up again, and the
                // keeping starts again from that stamp, one grid for both (#394)
                val p = app.reelmark.camera.TakeKind.paceFrame(due, last, ts, paceNs) ?: return -1L
                due = p[0]
                last = p[1]
                // the first frame after a resume is never stamped before it (#440)
                if (r >= 0 && last < r) {
                    last = r
                    due = r + paceNs
                }
                return last
            }
            if (lapseNs <= 0L) return ts
            due = app.reelmark.camera.TakeKind.lapseKeep(due, ts, lapseNs) ?: return -1L
            last = if (last < 0) ts else last + stepNs
            return last
        }
    }

    // ---- long exposure (#273): frames stacked on the GPU (GL thread, except the flags) ----
    private var stackFb = 0
    private var stackTex = 0
    private var stackW = 0
    private var stackH = 0
    private var stackKind = STACK_LIGHT
    private var stackMap = FloatArray(8)
    private var stackProg: Prog? = null
    /** Frames added to the stack so far. */
    @Volatile var stackFrames = 0
        private set
    /** Frames are being stacked now. */
    @Volatile var stacking = false
        private set
    /** The stack is kept in half floats (else 8 bits: averages over many frames round off). */
    @Volatile var stackHalfFloat = false
        private set

    private enum class State { STARTING, READY, FAILED }

    /** A compiled program and its locations. */
    private class Prog(val id: Int, val aPos: Int, val aTex: Int, val uST: Int, val uLut: Int, val uN: Int, val uTile: Int)

    private val thread = HandlerThread("rm-gl")
    private lateinit var h: Handler
    private var dpy: EGLDisplay = EGL14.EGL_NO_DISPLAY
    private var ctx: EGLContext = EGL14.EGL_NO_CONTEXT
    private var cfg: EGLConfig? = null
    private var pbuffer: EGLSurface = EGL14.EGL_NO_SURFACE
    private var oesTex = 0
    private var plain: Prog? = null
    private val programs = HashMap<String, Prog?>()
    private var st: SurfaceTexture? = null
    @Volatile private var input: Surface? = null
    private val stMatrix = FloatArray(16)
    private val targets = CopyOnWriteArrayList<Target>()
    private val posBuf = floats(floatArrayOf(-1f, -1f, 1f, -1f, -1f, 1f, 1f, 1f))
    /** The same quad upside down, for stills: read back top row first (#178). */
    private val posFlipBuf = floats(floatArrayOf(-1f, 1f, 1f, 1f, -1f, -1f, 1f, -1f))
    private val texBuf = floats(FloatArray(8))
    @Volatile private var inW = 1280
    @Volatile private var inH = 960
    @Volatile private var state = State.STARTING
    @Volatile var frameCount = 0L
        private set

    // colour pipeline (GL thread)
    private var convert = ColourPlan.Convert.NONE
    private var strength = app.reelmark.camera.colour.LogStrength.NORMAL
    private var interp = Lut.Interp.TETRAHEDRAL
    private var lutTex = 0
    private var lutLoaded: Lut? = null
    private var lutSize = 0
    /** OpenGL ES 3 with external textures in ESSL 3: the LUT is a real 3D texture. */
    @Volatile var lut3d = false
        private set
    /** The surfaces really are 10 bits per channel. */
    @Volatile var surfaces10 = false
        private set
    /** The GPU has a recordable 10-bit (RGBA1010102) config, whatever this pipeline uses (#187). */
    @Volatile var tenBitAvailable = false
        private set
    /** OpenGL ES 3 context (10-bit LUT textures and asynchronous still read-back, #177, #178). */
    private var es3 = false
    /** Window surfaces can be tagged BT.2020 HLG (EGL_EXT_gl_colorspace_bt2020_hlg, #164). */
    @Volatile var hlgSurfaces = false
        private set
    /** The table the GPU has now (null: none); [Target.applyLut] uses it from the next frame (#160). */
    @Volatile var uploadedLut: Lut? = null
        private set

    /** Start the GL thread and create the input surface in the background (it is needed only
     *  when the camera session is built, a few hundred ms later); [onReady] runs on the GL thread
     *  once set-up has finished (working or not). Right after, every colour program is compiled
     *  and drawn once (#159), long before a take can start, never during one (#160). */
    fun start(onReady: (() -> Unit)?) {
        thread.start()
        h = Handler(thread.looper)
        h.post {
            state = try {
                check(!failForTest) { "GL setup failure requested for a test" }
                if (delayForTestMs > 0)
                    SystemClock.sleep(delayForTestMs)
                initGl()
                State.READY
            } catch (e: RuntimeException) {
                Log.e(TAG, "GL setup failed", e)
                State.FAILED
            }
            ready.countDown()
            onReady?.invoke()
            if (state == State.READY)
                h.post { warmUp() }
        }
    }

    /** One throwaway 16 x 16 draw through every colour program (#159: the emulator's GPU gave a
     *  blank first colour draw on the tiled path): every conversion and interpolation, with the
     *  LUT and without it, since a 'Log in clip' clip target draws the conversion alone (#189).
     *  One program per GL task, so a frame, a new target or a still waits for one program at most,
     *  not the whole warm-up (#189); each task puts the LUT and conversion back as it found them. */
    private fun warmUp() {
        val t0 = SystemClock.uptimeMillis()
        val combos = warmCombos()
        val table = Lut.of("warm-up", 2) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }
        var k = 0
        fun step() {
            if (state != State.READY) return
            val w = combos[k++]
            val keepLut = lutLoaded
            val keepC = convert
            val keepI = interp
            try {
                if (w.lut && lutTex == 0) uploadLut(table, quiet = true)   // a LUT program needs a table bound
                convert = w.convert
                interp = w.interp
                grabOnGl(16, 16, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), true, w.lut, false)
            } catch (e: Throwable) {
                Log.w(TAG, "colour warm-up failed", e)
            }
            GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
            convert = keepC
            interp = keepI
            if (lutLoaded === table) uploadLut(keepLut, quiet = true)
            if (k < combos.size) {
                h.post { step() }
            } else {
                warmedUp = true
                Log.i(TAG, "colour programs warmed up in ${SystemClock.uptimeMillis() - t0} ms (${programs.size} programs)")
            }
        }
        step()
    }

    /** Set once the warm-up has compiled every program (#189). */
    @Volatile private var warmedUp = false

    /** Counted down once set-up has finished, working or not (the LUT loader waits for it, #189). */
    private val ready = CountDownLatch(1)

    /** Waits up to [ms] for set-up to finish (any thread but rm-gl); true if it is working. */
    fun awaitReady(ms: Long): Boolean {
        ready.await(ms, java.util.concurrent.TimeUnit.MILLISECONDS)
        return isOk
    }

    /** Packs [lut] in the form [uploadLut] will send (3D or tiled, 8 or 10 bits), on the caller's
     *  thread, so the GL thread only uploads, also for a LUT arriving during a take (#189). Call
     *  after [awaitReady]. */
    fun prepack(lut: Lut) {
        val deep = lutTenBit(es3, surfaces10)
        when {
            lut3d && deep -> lut.packed3d10
            lut3d -> lut.packed3d
            deep -> lut.packedTiled10
            else -> lut.packedTiled
        }
    }

    /** Whether the GPU pipeline is set up and working; without it nothing can be recorded. */
    val isOk: Boolean get() = state == State.READY

    /** Set-up has finished and failed (as opposed to still starting, #85). */
    val isFailed: Boolean get() = state == State.FAILED

    val inputSurface: Surface? get() = input

    val inputWidth: Int get() = inW
    val inputHeight: Int get() = inH

    /** The camera stream size for the input (set before the camera session is built). */
    fun setInputSize(w: Int, h: Int) {
        inW = w
        inH = h
        st?.setDefaultBufferSize(w, h)
    }

    /** The colour pipeline for every target with [Target.colour]: [convert] first, then [lut]
     *  (null: none) on targets with [Target.applyLut]. Uploads the table on the GL thread. */
    fun setColour(convert: ColourPlan.Convert, lut: Lut?, interp: Lut.Interp,
                  strength: app.reelmark.camera.colour.LogStrength = app.reelmark.camera.colour.LogStrength.NORMAL) {
        if (!isOk) return
        h.post {
            this.convert = convert
            this.strength = strength
            this.interp = interp
            if (lut !== lutLoaded) uploadLut(lut)
        }
    }

    /** Make an encoder surface a target (on the GL thread; waits until done). Returns null if the
     *  pipeline isn't working or the surface can't be used (#61). [hlg]: the surface is tagged
     *  BT.2020 HLG, so the encoder takes the camera's HLG picture as HLG (#164; only where
     *  [hlgSurfaces]). [bt709]: an encoder surface of an 8-bit or SDR clip, tagged BT.709 so the
     *  encoder doesn't pick its own colour tags (0.5.2: a 4K clip came out tagged BT.2020). */
    fun addTarget(s: Surface, w: Int, hgt: Int, hlg: Boolean = false, bt709: Boolean = false): Target? {
        if (!isOk)
            return null
        val t = Target(s, w, hgt)
        val done = CountDownLatch(1)
        val lock = Any()
        var added = false
        var givenUp = false
        if (hlg && hlgRefusedForTest) {
            Log.e(TAG, "eglCreateWindowSurface (BT.2020 HLG) refused: hlg_refused test hook")
            return null
        }
        val attribs = if (hlg && hlgSurfaces) intArrayOf(EGL_GL_COLORSPACE, EGL_GL_COLORSPACE_BT2020_HLG, EGL14.EGL_NONE)
        else intArrayOf(EGL14.EGL_NONE)
        val posted = h.post {
            try {
                val egl = EGL14.eglCreateWindowSurface(dpy, cfg, s, attribs, 0)
                if (egl == null || egl == EGL14.EGL_NO_SURFACE) {
                    Log.e(TAG, "eglCreateWindowSurface failed " + EGL14.eglGetError())
                    return@post
                }
                // after the EGL surface: making it sets the data space to "unknown" (0.5.2)
                if (bt709 && !hlg) SurfaceTags.bt709(s)
                synchronized(lock) {
                    if (givenUp) {
                        // the caller stopped waiting: don't leave an orphaned surface (#98)
                        EGL14.eglDestroySurface(dpy, egl)
                        return@post
                    }
                    t.egl = egl
                    targets.add(t)
                    added = true
                }
            } catch (e: RuntimeException) {
                Log.e(TAG, "can't add a target", e)
            } finally {
                done.countDown()
            }
        }
        if (!posted)
            return null   // the pipeline has shut down
        val inTime = await(done)
        synchronized(lock) {
            if (!inTime) {
                givenUp = true
                if (added)
                    removeTarget(t)   // it arrived after all, too late: take it out again
                return null
            }
            return if (added) t else null
        }
    }

    fun removeTarget(t: Target?) {
        if (t == null)
            return
        t.active = false
        val done = CountDownLatch(1)
        val posted = h.post {
            targets.remove(t)
            if (t.egl != EGL14.EGL_NO_SURFACE) {
                EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
                EGL14.eglDestroySurface(dpy, t.egl)
                t.egl = EGL14.EGL_NO_SURFACE
            }
            done.countDown()
        }
        if (posted)   // once the pipeline has shut down there is nothing to wait for (#95)
            await(done)
    }

    /** Sets a target's texture mapping (see [mapping]). */
    fun setMapping(t: Target, tex: FloatArray) {
        t.tex = tex
    }

    /** The current frame drawn at [w] x [hgt] with [tex] mapping and, with [colour], the colour
     *  pipeline ([applyLut]: with the LUT): a still. Null if the pipeline isn't working or the
     *  GPU took longer than two seconds. Any thread but the GL thread. */
    fun grab(w: Int, hgt: Int, tex: FloatArray, colour: Boolean, applyLut: Boolean, conv: ColourPlan.Convert? = null): Bitmap? {
        if (!isOk || w <= 0 || hgt <= 0)
            return null
        // the copy's memory is found here, on the caller's (the still) thread, never on the GL
        // thread that feeds the recorders (#198)
        val out = try {
            ByteBuffer.allocateDirect(w * hgt * 4).order(ByteOrder.nativeOrder())
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "no memory for a ${w}x$hgt still", e)
            return null
        }
        var pixels: ByteBuffer? = null
        val done = CountDownLatch(1)
        val posted = h.post {
            var handedOn = false
            try {
                if (grabOnGl(w, hgt, tex, colour, applyLut, true, conv)) {
                    if (es3) {
                        // OpenGL ES 3: the read goes into a pixel buffer without waiting (#178);
                        // it is copied out only once the GPU has finished it (a fence, checked
                        // without waiting in later tasks, between frames), so the GL thread never
                        // stalls on it (#191)
                        val fence = startPboRead(w, hgt)
                        val t0 = SystemClock.uptimeMillis()
                        var polls = 0
                        fun poll() {
                            val signalled = fence == null || GLES30.glClientWaitSync(fence, 0, 0).let {
                                it == GLES30.GL_ALREADY_SIGNALED || it == GLES30.GL_CONDITION_SATISFIED || it == GLES30.GL_WAIT_FAILED
                            }
                            // the pipeline was released meanwhile: its buffer is gone (#229)
                            if (glReleased) {
                                Log.w(TAG, "still read-back stopped: the pipeline was released (#229)")
                                done.countDown()
                                return
                            }
                            if (!signalled && SystemClock.uptimeMillis() - t0 < 2000) {
                                polls++
                                if (!h.postDelayed({ poll() }, 2))
                                    done.countDown()   // the thread is quitting (#229)
                                return
                            }
                            if (fence != null) GLES30.glDeleteSync(fence)
                            // copied out in slices, one GL task each, so frames are drawn between
                            // them (#198); the buffer stays mapped until the last slice or an error
                            copyOut(w, hgt, out, t0, polls) { ok ->
                                if (ok) pixels = out
                                done.countDown()
                            }
                        }
                        handedOn = h.post { poll() }
                    } else {
                        GLES20.glReadPixels(0, 0, w, hgt, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, out)
                        pixels = out
                    }
                }
            } catch (e: Throwable) {
                // out of memory included: a still never takes the take down with it (#176)
                Log.e(TAG, "grab failed", e)
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                if (!handedOn) done.countDown()
            }
        }
        // up to 2 s for the GPU (the fence), then the slices: 4 s in all
        if (!posted || !await(done, 4)) return null
        val p = pixels ?: return null
        // the bitmap is made on the caller's thread (the still thread), not the GL thread
        return try {
            Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(p.rewind()) }
        } catch (e: OutOfMemoryError) {
            Log.e(TAG, "no memory for a ${w}x$hgt still", e)
            null
        }
    }

    /** Self-test (A5): the same camera frame drawn twice in one GL task, without and then with
     *  the colour pipeline, read straight back. A comparison of the two measures the pipeline
     *  alone: two separate grabs of a live picture also differ by the camera's noise and exposure
     *  from frame to frame (on the test phone's dark test picture, about 3 levels). Small sizes only. */
    fun grabPairForTest(w: Int, hgt: Int, tex: FloatArray): Pair<Bitmap, Bitmap>? {
        if (!isOk || w <= 0 || hgt <= 0) return null
        var out: Pair<Bitmap, Bitmap>? = null
        val done = CountDownLatch(1)
        val posted = h.post {
            try {
                val plain = ByteBuffer.allocateDirect(w * hgt * 4).order(ByteOrder.nativeOrder())
                val graded = ByteBuffer.allocateDirect(w * hgt * 4).order(ByteOrder.nativeOrder())
                if (grabOnGl(w, hgt, tex, false, false, true)) {
                    GLES20.glReadPixels(0, 0, w, hgt, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, plain)
                    if (grabOnGl(w, hgt, tex, true, true, true)) {
                        GLES20.glReadPixels(0, 0, w, hgt, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, graded)
                        out = Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(plain.rewind()) } to
                                Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(graded.rewind()) }
                    }
                }
            } catch (e: Throwable) {
                Log.e(TAG, "test pair grab failed", e)
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                done.countDown()
            }
        }
        if (!posted || !await(done, 4)) return null
        return out
    }

    private var pbo = 0
    private var pboSize = 0

    /** Starts the read into the pixel buffer; returns a fence that signals when it is done (null:
     *  none could be made, then the copy-out simply maps). */
    private fun startPboRead(w: Int, hgt: Int): Long? {
        val size = w * hgt * 4
        if (pbo == 0) {
            val ids = IntArray(1)
            GLES30.glGenBuffers(1, ids, 0)
            pbo = ids[0]
        }
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
        if (size != pboSize) {
            GLES30.glBufferData(GLES30.GL_PIXEL_PACK_BUFFER, size, null, GLES30.GL_STREAM_READ)
            pboSize = size
        }
        GLES30.glReadPixels(0, 0, w, hgt, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, 0)
        GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
        val fence = GLES30.glFenceSync(GLES30.GL_SYNC_GPU_COMMANDS_COMPLETE, 0)
        GLES20.glFlush()   // so the fence can signal while the GL thread does other work
        return if (fence == 0L) null else fence
    }

    /** Copies the pixel buffer into [out] (allocated by the caller, #190, #198) in slices of
     *  [SLICE] bytes, one GL task per slice, the buffer kept mapped in between and unmapped after
     *  the last slice and on any error (#190); [done] gets whether it all arrived. */
    private fun copyOut(w: Int, hgt: Int, out: ByteBuffer, t0: Long, polls: Int, done: (Boolean) -> Unit) {
        val size = w * hgt * 4
        var mapped: ByteBuffer? = null
        var off = 0
        var slices = 0
        var worst = 0L
        fun unmap() {
            if (mapped == null) return
            EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
            GLES30.glUnmapBuffer(GLES30.GL_PIXEL_PACK_BUFFER)
            GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
            mapped = null
        }
        // release()'s GL task unmaps a buffer left mapped between slices, while the context is
        // still there (#229)
        copyOutUnmap = { unmap() }
        fun finish(ok: Boolean) {
            copyOutUnmap = null
            done(ok)
        }
        fun slice() {
            val c0 = SystemClock.uptimeMillis()
            // a slice queued behind the release: the buffer was unmapped and freed with the
            // context, so nothing is read from it (#229)
            if (glReleased) {
                Log.w(TAG, "still copy-out stopped: the pipeline was released (#229)")
                copyOutUnmap = null
                done(false)
                return
            }
            try {
                if (mapped == null) {
                    EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
                    GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, pbo)
                    mapped = GLES30.glMapBufferRange(GLES30.GL_PIXEL_PACK_BUFFER, 0, size, GLES30.GL_MAP_READ_BIT) as? ByteBuffer
                    GLES30.glBindBuffer(GLES30.GL_PIXEL_PACK_BUFFER, 0)
                    if (mapped == null) {
                        Log.e(TAG, "still read-back: the pixel buffer can't be mapped")
                        finish(false)
                        return
                    }
                    if (pboOomOnceForTest) {
                        pboOomOnceForTest = false
                        throw OutOfMemoryError("pbo_oom test hook")
                    }
                }
                val m = mapped ?: return
                val n = minOf(SLICE, size - off)
                val part = m.duplicate()
                part.position(off)
                part.limit(off + n)
                out.position(off)
                out.put(part)
                off += n
                slices++
                worst = maxOf(worst, SystemClock.uptimeMillis() - c0)
                if (off < size) {
                    // test hook (#229): release() called between two slices, its task landing
                    // ahead of the next slice, which is posted before the thread is told to quit
                    val releaseNow = releaseMidCopyForTest
                    if (releaseNow) {
                        releaseMidCopyForTest = false
                        Log.i(TAG, "release between two slices requested for a test")
                        h.post { releaseOnGl() }
                    }
                    if (!h.post { slice() }) {
                        // the thread is quitting (release): unmapped now, while the context is still there
                        unmap()
                        finish(false)
                    }
                    if (releaseNow) thread.quitSafely()
                    return
                }
                unmap()
                out.rewind()
                Log.i(TAG, "still ${w}x$hgt copied out in $slices slices of up to ${SLICE / (1024 * 1024)} MB, the longest " +
                        "$worst ms on the GL thread, ${SystemClock.uptimeMillis() - t0} ms after the read ($polls checks)")
                finish(true)
            } catch (e: Throwable) {
                // out of memory included: the buffer is never left mapped (#190)
                Log.e(TAG, "still read-back failed", e)
                try {
                    unmap()
                } catch (_: Throwable) {
                    // nothing more to undo
                }
                finish(false)
            }
        }
        slice()
    }

    /** Set by the release task; read on the GL thread only (#229). */
    private var glReleased = false

    /** Unmaps the still's pixel buffer while a copy-out keeps it mapped between slices (#229). */
    private var copyOutUnmap: (() -> Unit)? = null

    // the stills' framebuffer, kept for the pipeline's life and remade only for a new size: a GPU
    // (the emulator's) gave a blank LUT when the table's texture took the name of a framebuffer
    // texture just deleted, so these names are never freed while LUTs come and go
    private var grabFb = 0
    private var grabTex = 0
    private var grabW = 0
    private var grabH = 0

    /** Draws the frame into the stills' framebuffer (left bound for the read); [flip]: upside
     *  down, so GL's bottom-first rows come out top-first and nothing is flipped on the CPU (#178). */
    private fun grabOnGl(w: Int, hgt: Int, tex: FloatArray, colour: Boolean, applyLut: Boolean, flip: Boolean,
                         conv: ColourPlan.Convert? = null): Boolean {
        EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
        val ids = IntArray(1)
        if (grabFb == 0) {
            GLES20.glGenTextures(1, ids, 0)
            grabTex = ids[0]
            GLES20.glGenFramebuffers(1, ids, 0)
            grabFb = ids[0]
        }
        if (w != grabW || hgt != grabH) {
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, grabTex)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, hgt, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            // bound to no unit afterwards: unit 0 holds the camera picture
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
            grabW = w
            grabH = hgt
        }
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, grabFb)
        GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, grabTex, 0)
        if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE)
            return false
        draw(w, hgt, tex, colour, applyLut, flip, conv)
        return true
    }

    // ------------------------------------------------------------------------------------------

    private fun chooseConfig(es3: Boolean, bits: Int): EGLConfig? {
        val attr = intArrayOf(EGL14.EGL_RED_SIZE, bits, EGL14.EGL_GREEN_SIZE, bits, EGL14.EGL_BLUE_SIZE, bits,
                EGL14.EGL_ALPHA_SIZE, if (bits == 10) 2 else 8,
                EGL14.EGL_RENDERABLE_TYPE, if (es3) EGL_OPENGL_ES3_BIT else EGL14.EGL_OPENGL_ES2_BIT, EGL_RECORDABLE_ANDROID, 1,
                EGL14.EGL_SURFACE_TYPE, EGL14.EGL_WINDOW_BIT or EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE)
        val configs = arrayOfNulls<EGLConfig>(1)
        val num = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attr, 0, configs, 0, 1, num, 0) || num[0] < 1) return null
        val c = configs[0] ?: return null
        if (bits == 10) {
            // a config with 8-bit channels may come back as "at least 10": check
            val red = IntArray(1)
            EGL14.eglGetConfigAttrib(dpy, c, EGL14.EGL_RED_SIZE, red, 0)
            if (red[0] != 10) return null
        }
        return c
    }

    private fun initGl() {
        dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        val v = IntArray(2)
        EGL14.eglInitialize(dpy, v, 0, v, 1)
        // OpenGL ES 3 for the 3D LUT texture where there is one; ES 2 otherwise (#61: every step checked)
        var es3 = true
        var c = (if (tenBit) chooseConfig(true, 10) else null) ?: chooseConfig(true, 8)
        if (c == null) {
            es3 = false
            c = (if (tenBit) chooseConfig(false, 10) else null) ?: chooseConfig(false, 8)
        }
        check(c != null) { "no recordable EGL config" }
        cfg = c
        val red = IntArray(1)
        EGL14.eglGetConfigAttrib(dpy, c, EGL14.EGL_RED_SIZE, red, 0)
        surfaces10 = red[0] == 10
        // whether this GPU has recordable 10-bit surfaces at all, also when this pipeline asked
        // for 8 bits: 10-bit codecs are offered only then (#187)
        tenBitAvailable = surfaces10 || chooseConfig(es3, 10) != null
        ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, if (es3) 3 else 2, EGL14.EGL_NONE), 0)
        if (ctx == EGL14.EGL_NO_CONTEXT && es3) {
            es3 = false
            ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        }
        check(ctx != EGL14.EGL_NO_CONTEXT) { "eglCreateContext failed " + EGL14.eglGetError() }
        pbuffer = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        check(pbuffer != EGL14.EGL_NO_SURFACE) { "eglCreatePbufferSurface failed " + EGL14.eglGetError() }
        check(EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)) { "eglMakeCurrent failed " + EGL14.eglGetError() }
        lut3d = es3 && !tiledLutForTest && (GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: "").contains("GL_OES_EGL_image_external_essl3")
        this.es3 = es3
        hlgSurfaces = (EGL14.eglQueryString(dpy, EGL14.EGL_EXTENSIONS) ?: "").contains("EGL_EXT_gl_colorspace_bt2020_hlg")

        val tex = IntArray(1)
        GLES20.glGenTextures(1, tex, 0)
        oesTex = tex[0]
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)

        val s = SurfaceTexture(oesTex)
        s.setDefaultBufferSize(inW, inH)
        s.setOnFrameAvailableListener(this, h)
        st = s
        input = Surface(s)

        // debug test hook: a fragment shader whose varying doesn't match
        val fs = if (badShaderForTest) "precision mediump float; varying vec3 w; void main(){ gl_FragColor = vec4(w, 1.0); }"
        else FRAGMENT_SHADER
        plain = prog(link(compile(GLES20.GL_VERTEX_SHADER, VERTEX_SHADER), compile(GLES20.GL_FRAGMENT_SHADER, fs)))
        Log.i(TAG, "GL ready: OpenGL ES ${if (es3) 3 else 2}, LUT as ${if (lut3d) "3D texture" else "tiled 2D texture"}, " +
                "${red[0]}-bit surfaces, 10-bit recordable ${if (tenBitAvailable) "available" else "not available"}, " +
                "HLG surface tag ${if (hlgSurfaces) "available" else "not available"}")
    }

    private fun prog(id: Int) = Prog(id, GLES20.glGetAttribLocation(id, "aPos"), GLES20.glGetAttribLocation(id, "aTex"),
            GLES20.glGetUniformLocation(id, "uST"), GLES20.glGetUniformLocation(id, "uLut"),
            GLES20.glGetUniformLocation(id, "uN"), GLES20.glGetUniformLocation(id, "uTile"))

    /** The colour program for the current conversion, LUT and interpolation (compiled once). A
     *  shader the GPU refuses falls back to the plain picture (logged once). */
    private fun colourProg(applyLut: Boolean, conv: ColourPlan.Convert = convert): Prog? {
        val lut = applyLut && lutTex != 0
        val key = programKey(conv, lut, interp, lut3d, strength) ?: return plain
        return programs.getOrPut(key) {
            // after the warm-up every program should already be here: say so if one isn't (#189)
            if (warmedUp) Log.w(TAG, "colour program $key compiled after the warm-up")
            try {
                prog(link(compile(GLES20.GL_VERTEX_SHADER, ColourShader.vertex(lut3d)),
                        compile(GLES20.GL_FRAGMENT_SHADER, ColourShader.fragment(lut3d, conv, lut, interp, strength))))
            } catch (e: RuntimeException) {
                Log.e(TAG, "colour shader $key refused; drawing the plain picture", e)
                null
            }
        } ?: plain
    }

    private fun uploadLut(lut: Lut?, quiet: Boolean = false) {
        EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
        if (lutTex != 0) {
            GLES20.glDeleteTextures(1, intArrayOf(lutTex), 0)
            lutTex = 0
        }
        lutLoaded = lut
        uploadedLut = null
        if (lut == null) return
        // on 10-bit surfaces (OpenGL ES 3) the table is 10 bits a channel too, so a look on a
        // 10-bit clip isn't rounded to 1/255 at every node (#177)
        val deep = lutTenBit(es3, surfaces10)
        val internal = if (deep) GLES30.GL_RGB10_A2 else GLES30.GL_RGBA8
        val type = if (deep) GLES30.GL_UNSIGNED_INT_2_10_10_10_REV else GLES20.GL_UNSIGNED_BYTE
        val ids = IntArray(1)
        GLES20.glGenTextures(1, ids, 0)
        lutTex = ids[0]
        lutSize = lut.size
        val t0 = SystemClock.uptimeMillis()
        // the table lives on unit 1 only; unit 0 is the camera picture's
        GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
        if (lut3d) {
            GLES20.glBindTexture(GLES30.GL_TEXTURE_3D, lutTex)
            for (p in intArrayOf(GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_TEXTURE_WRAP_T, GLES30.GL_TEXTURE_WRAP_R))
                GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, p, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES30.GL_TEXTURE_3D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            GLES30.glTexImage3D(GLES30.GL_TEXTURE_3D, 0, internal, lut.size, lut.size, lut.size, 0,
                    GLES20.GL_RGBA, type, ByteBuffer.wrap(if (deep) lut.packed3d10 else lut.packed3d))
        } else {
            val tl = Lut.Tiles(lut.size)
            GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, lutTex)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
            GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
            GLES20.glPixelStorei(GLES20.GL_UNPACK_ALIGNMENT, 1)
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, if (deep) internal else GLES20.GL_RGBA, tl.width, tl.height, 0,
                    GLES20.GL_RGBA, type, ByteBuffer.wrap(if (deep) lut.packedTiled10 else lut.packedTiled))
        }
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        uploadedLut = lut
        if (!quiet) Log.i(TAG, "LUT '${lut.name}' (${lut.size} points) uploaded in ${SystemClock.uptimeMillis() - t0} ms")
    }

    /** One draw of the current frame into the bound surface or framebuffer. */
    private fun draw(w: Int, hgt: Int, tex: FloatArray, colour: Boolean, applyLut: Boolean, flip: Boolean = false,
                     conv: ColourPlan.Convert? = null) {
        val p = (if (conv != null) colourProg(applyLut && colour, conv) else if (colour) colourProg(applyLut) else plain) ?: return
        GLES20.glViewport(0, 0, w, hgt)
        GLES20.glUseProgram(p.id)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES11Ext.GL_TEXTURE_EXTERNAL_OES, oesTex)
        if (p !== plain && p.uLut >= 0 && lutTex != 0) {
            GLES20.glActiveTexture(GLES20.GL_TEXTURE1)
            GLES20.glBindTexture(if (lut3d) GLES30.GL_TEXTURE_3D else GLES20.GL_TEXTURE_2D, lutTex)
            GLES20.glUniform1i(p.uLut, 1)
            GLES20.glUniform1f(p.uN, lutSize.toFloat())
            if (!lut3d) {
                val tl = Lut.Tiles(lutSize)
                GLES20.glUniform3f(p.uTile, tl.cols.toFloat(), 1f / tl.width, 1f / tl.height)
            }
            GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        }
        GLES20.glUniformMatrix4fv(p.uST, 1, false, stMatrix, 0)
        val pos = if (flip) posFlipBuf else posBuf
        pos.position(0)
        GLES20.glVertexAttribPointer(p.aPos, 2, GLES20.GL_FLOAT, false, 0, pos)
        GLES20.glEnableVertexAttribArray(p.aPos)
        texBuf.position(0)
        texBuf.put(tex).position(0)
        GLES20.glVertexAttribPointer(p.aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)
        GLES20.glEnableVertexAttribArray(p.aTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
    }

    // debug builds: the GPU work per frame, logged every 300 frames (docs/PERFORMANCE.md)
    private var timedNs = 0L
    private var timedFrames = 0
    private var timedDraws = 0

    override fun onFrameAvailable(surfaceTexture: SurfaceTexture) {
        val t0 = System.nanoTime()
        frame(surfaceTexture)
        if (net.sourceforge.opencamera.BuildConfig.DEBUG) {
            timedNs += System.nanoTime() - t0
            if (++timedFrames == 300) {
                Log.i(TAG, String.format(java.util.Locale.US, "GL frame: %.2f ms average over 300 frames, %.1f draws a frame, colour %s/%s",
                        timedNs / 300e6, timedDraws / 300.0, convert, lutLoaded?.name ?: "no LUT"))
                timedNs = 0
                timedFrames = 0
                timedDraws = 0
            }
        }
    }

    private fun frame(surfaceTexture: SurfaceTexture) {
        val s = st ?: return
        EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
        try {
            s.updateTexImage()
        } catch (e: RuntimeException) {
            return
        }
        frameCount++
        s.getTransformMatrix(stMatrix)
        if (stacking) addToStack()
        var ts = s.timestamp
        // camera timestamps may count time asleep (boot time); recorders expect the monotonic clock
        val mono = System.nanoTime()
        val boot = SystemClock.elapsedRealtimeNanos()
        if (abs(ts - boot) < abs(ts - mono))
            ts -= boot - mono
        for (t in targets) {
            if (!t.active || t.egl == EGL14.EGL_NO_SURFACE)
                continue
            // a timelapse draws only its interval's frames, on its own clock (0.5.2)
            val outTs = t.stamp(ts)
            if (outTs < 0)
                continue
            if (!EGL14.eglMakeCurrent(dpy, t.egl, t.egl, ctx)) {
                eglFailed(t, "eglMakeCurrent")
                continue   // not counted: the encoder got nothing (#131)
            }
            val d0 = if (t.frames == 0L) System.nanoTime() else 0L
            if (t.showStack && stacking) drawStack(t.width, t.height, stackView(t.width, t.height), false)
            else draw(t.width, t.height, t.tex, t.colour, t.applyLut, conv = t.convertOverride)
            timedDraws++
            if (d0 != 0L && net.sourceforge.opencamera.BuildConfig.DEBUG)
                Log.i(TAG, String.format(java.util.Locale.US, "first draw of a %dx%d target (LUT %b): %.1f ms",
                        t.width, t.height, t.colour && t.applyLut, (System.nanoTime() - d0) / 1e6))
            EGLExt.eglPresentationTimeANDROID(dpy, t.egl, outTs)
            if (!EGL14.eglSwapBuffers(dpy, t.egl)) {
                // the encoder's surface is gone or broken: the frame didn't reach it, so it isn't
                // counted and the dropped-frame watch can see it (#131)
                eglFailed(t, "eglSwapBuffers")
                continue
            }
            if (t.frames == 0L) t.firstStampNs = outTs   // the clip's time zero, for track mode (#297)
            if (t.counting) t.ring.add(outTs)
            if (t.frames++ == 0L)
                t.onFirstFrame?.invoke()
        }
    }

    /** Logs a target's first EGL failure only (they repeat every frame). */
    private fun eglFailed(t: Target, call: String) {
        if (!t.eglErrorLogged) {
            t.eglErrorLogged = true
            Log.w(TAG, "$call failed for a ${t.width}x${t.height} target: EGL error 0x" + Integer.toHexString(EGL14.eglGetError()))
        }
    }

    // ------------------------------------------------------------------------------------------
    // long exposure (#273)

    /** Starts stacking frames of [w] x [h] drawn with [tex] (upright, as the screen shows them):
     *  [kind] STACK_LIGHT keeps each pixel's brightest value (light trails, stars), STACK_WATER
     *  their average (smooth water, crowds gone), STACK_BULB adds the light up (a dim scene gets
     *  brighter, as with a long shutter). False when the GPU can't (OpenGL ES 2). */
    fun startStack(kind: Int, w: Int, h: Int, tex: FloatArray): Boolean {
        if (!isOk || !es3 || w <= 0 || h <= 0) return false
        var ok = false
        val done = CountDownLatch(1)
        val posted = this.h.post {
            try {
                ok = setUpStack(w, h)
                if (ok) {
                    stackKind = kind
                    stackMap = tex
                    stackFrames = 0
                    stacking = true
                    Log.i(TAG, "stacking ${w}x$h frames (${STACK_NAMES.getOrElse(kind) { "?" }}), " +
                            if (stackHalfFloat) "half-float" else "8-bit")
                }
            } catch (e: Throwable) {
                Log.e(TAG, "stack set-up failed", e)
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                done.countDown()
            }
        }
        return posted && await(done) && ok
    }

    /** Stops adding frames (the stack stays until the next start). */
    fun stopStack() {
        stacking = false
    }

    private fun setUpStack(w: Int, h: Int): Boolean {
        EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
        val ids = IntArray(1)
        if (stackFb == 0) {
            GLES20.glGenFramebuffers(1, ids, 0)
            stackFb = ids[0]
            GLES20.glGenTextures(1, ids, 0)
            stackTex = ids[0]
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, stackTex)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MIN_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_MAG_FILTER, GLES20.GL_LINEAR)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_S, GLES20.GL_CLAMP_TO_EDGE)
        GLES20.glTexParameteri(GLES20.GL_TEXTURE_2D, GLES20.GL_TEXTURE_WRAP_T, GLES20.GL_CLAMP_TO_EDGE)
        // half floats where the GPU can draw into them, so an average over hundreds of frames
        // doesn't round every step to 1/255
        val ext = GLES20.glGetString(GLES20.GL_EXTENSIONS) ?: ""
        var half = ext.contains("GL_EXT_color_buffer_half_float") || ext.contains("GL_EXT_color_buffer_float")
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, stackFb)
        if (half) {
            GLES30.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES30.GL_RGBA16F, w, h, 0, GLES20.GL_RGBA, GLES30.GL_HALF_FLOAT, null)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, stackTex, 0)
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) half = false
        }
        if (!half) {
            GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, h, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
            GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, stackTex, 0)
            if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) != GLES20.GL_FRAMEBUFFER_COMPLETE) return false
        }
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
        stackHalfFloat = half
        stackW = w
        stackH = h
        GLES20.glViewport(0, 0, w, h)
        GLES20.glClearColor(0f, 0f, 0f, 0f)
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT)
        if (stackProg == null)
            stackProg = prog(link(compile(GLES20.GL_VERTEX_SHADER, STACK_VERTEX), compile(GLES20.GL_FRAGMENT_SHADER, STACK_FRAGMENT)))
        return true
    }

    /** Adds the frame just received to the stack (GL thread, in [frame]). */
    private fun addToStack() {
        if (stackFb == 0) return
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, stackFb)
        GLES20.glEnable(GLES20.GL_BLEND)
        val n = stackFrames + 1
        when (stackKind) {
            STACK_WATER -> {
                // a running average: the new frame weighs 1/n
                GLES20.glBlendEquation(GLES20.GL_FUNC_ADD)
                GLES20.glBlendColor(0f, 0f, 0f, 1f / n)
                GLES20.glBlendFunc(GLES20.GL_CONSTANT_ALPHA, GLES20.GL_ONE_MINUS_CONSTANT_ALPHA)
            }
            STACK_BULB -> {
                GLES20.glBlendEquation(GLES20.GL_FUNC_ADD)
                GLES20.glBlendColor(0f, 0f, 0f, BULB_WEIGHT)
                GLES20.glBlendFunc(GLES20.GL_CONSTANT_ALPHA, GLES20.GL_ONE)
            }
            else -> {
                GLES20.glBlendEquation(GLES30.GL_MAX)
                GLES20.glBlendFunc(GLES20.GL_ONE, GLES20.GL_ONE)
            }
        }
        draw(stackW, stackH, stackMap, false, false)
        GLES20.glDisable(GLES20.GL_BLEND)
        GLES20.glBlendEquation(GLES20.GL_FUNC_ADD)
        GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
        stackFrames = n
    }

    /** The stack's texture coordinates to fill a [w] x [h] target, its middle cropped to fit. */
    private fun stackView(w: Int, h: Int): FloatArray = mapping(stackW, stackH, 0, false, w, h)

    /** Draws the stack into the bound surface or framebuffer. */
    private fun drawStack(w: Int, h: Int, tex: FloatArray, flip: Boolean) {
        val p = stackProg ?: return
        GLES20.glViewport(0, 0, w, h)
        GLES20.glUseProgram(p.id)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, stackTex)
        val pos = if (flip) posFlipBuf else posBuf
        pos.position(0)
        GLES20.glVertexAttribPointer(p.aPos, 2, GLES20.GL_FLOAT, false, 0, pos)
        GLES20.glEnableVertexAttribArray(p.aPos)
        texBuf.position(0)
        texBuf.put(tex).position(0)
        GLES20.glVertexAttribPointer(p.aTex, 2, GLES20.GL_FLOAT, false, 0, texBuf)
        GLES20.glEnableVertexAttribArray(p.aTex)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
    }

    /** The stack as a picture (any thread but the GL thread); null if there is none. */
    fun grabStack(): Bitmap? {
        if (!isOk || stackFb == 0 || stackW <= 0) return null
        val w = stackW
        val hgt = stackH
        val out = try {
            ByteBuffer.allocateDirect(w * hgt * 4).order(ByteOrder.nativeOrder())
        } catch (e: OutOfMemoryError) {
            return null
        }
        var ok = false
        val done = CountDownLatch(1)
        val posted = h.post {
            try {
                EGL14.eglMakeCurrent(dpy, pbuffer, pbuffer, ctx)
                // drawn into the stills' framebuffer upside down, so rows come out top first
                if (grabFb == 0) {
                    val ids = IntArray(1)
                    GLES20.glGenTextures(1, ids, 0)
                    grabTex = ids[0]
                    GLES20.glGenFramebuffers(1, ids, 0)
                    grabFb = ids[0]
                }
                if (w != grabW || hgt != grabH) {
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, grabTex)
                    GLES20.glTexImage2D(GLES20.GL_TEXTURE_2D, 0, GLES20.GL_RGBA, w, hgt, 0, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, null)
                    GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, 0)
                    grabW = w
                    grabH = hgt
                }
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, grabFb)
                GLES20.glFramebufferTexture2D(GLES20.GL_FRAMEBUFFER, GLES20.GL_COLOR_ATTACHMENT0, GLES20.GL_TEXTURE_2D, grabTex, 0)
                if (GLES20.glCheckFramebufferStatus(GLES20.GL_FRAMEBUFFER) == GLES20.GL_FRAMEBUFFER_COMPLETE) {
                    drawStack(w, hgt, floatArrayOf(0f, 0f, 1f, 0f, 0f, 1f, 1f, 1f), true)
                    GLES20.glReadPixels(0, 0, w, hgt, GLES20.GL_RGBA, GLES20.GL_UNSIGNED_BYTE, out)
                    ok = true
                }
            } catch (e: Throwable) {
                Log.e(TAG, "stack read-back failed", e)
            } finally {
                GLES20.glBindFramebuffer(GLES20.GL_FRAMEBUFFER, 0)
                done.countDown()
            }
        }
        if (!posted || !await(done, 4) || !ok) return null
        return try {
            Bitmap.createBitmap(w, hgt, Bitmap.Config.ARGB_8888).apply { copyPixelsFromBuffer(out.rewind()) }
        } catch (e: OutOfMemoryError) {
            null
        }
    }

    fun release() {
        h.post { releaseOnGl() }
        thread.quitSafely()
    }

    /** The release itself, on the GL thread. A still being copied out loses its buffer here: it
     *  is unmapped first, and every later slice or check finds [glReleased] and stops (#229). */
    private fun releaseOnGl() {
        if (glReleased) return
        glReleased = true
        copyOutUnmap?.let {
            try {
                it()
            } catch (_: Throwable) {
                // the context is going anyway
            }
            copyOutUnmap = null
            Log.i(TAG, "a still's pixel buffer was unmapped at the release (#229)")
        }
        run {
            for (t in targets)
                if (t.egl != EGL14.EGL_NO_SURFACE)
                    EGL14.eglDestroySurface(dpy, t.egl)
            targets.clear()
            st?.release()
            input?.release()
            st = null
            input = null
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            EGL14.eglDestroySurface(dpy, pbuffer)
            EGL14.eglDestroyContext(dpy, ctx)
            EGL14.eglTerminate(dpy)
        }
    }

    companion object {
        private const val TAG = "FramePipeline"

        /** The colour program a target draws with: conversion, LUT on or off, interpolation and
         *  texture kind; null = the plain program (pure; unit-tested, #189). */
        fun programKey(convert: ColourPlan.Convert, lut: Boolean, interp: Lut.Interp, lut3d: Boolean,
                       strength: app.reelmark.camera.colour.LogStrength = app.reelmark.camera.colour.LogStrength.NORMAL): String? =
                if (convert == ColourPlan.Convert.NONE && !lut) null
                else "$convert/$lut/$interp/$lut3d" + if (strength == app.reelmark.camera.colour.LogStrength.NORMAL) "" else "/$strength"

        class WarmCombo(val convert: ColourPlan.Convert, val interp: Lut.Interp, val lut: Boolean)

        /** What the warm-up draws: every conversion and interpolation, with the LUT (a look
         *  target, the LUT preview) and without it (a 'Log in clip' clip target, #189). */
        fun warmCombos(): List<WarmCombo> = ColourPlan.Convert.entries.flatMap { c ->
            // HLG to Rec.709 is never followed by a LUT (#471)
            Lut.Interp.entries.flatMap { i -> (if (c == ColourPlan.Convert.HLG_TO_709) listOf(false) else listOf(true, false)).map { WarmCombo(c, i, it) } }
        }

        /** The LUT texture is 10 bits a channel (RGB10_A2): only on OpenGL ES 3 with 10-bit
         *  surfaces; 8-bit clips and OpenGL ES 2 keep RGBA8 (pure; unit-tested, #177, #196). */
        fun lutTenBit(es3: Boolean, surfaces10: Boolean) = es3 && surfaces10

        /** Long exposure kinds (#273): brightest pixel, average, light added up. */
        const val STACK_LIGHT = 0
        const val STACK_WATER = 1
        const val STACK_BULB = 2
        private val STACK_NAMES = arrayOf("brightest pixel", "average", "light added up")
        /** Each frame's share in a bulb stack: a still scene reaches its metered brightness after
         *  8 frames (a third of a second at 24 fps); dim scenes keep getting brighter. */
        const val BULB_WEIGHT = 1f / 8

        private const val STACK_VERTEX = "attribute vec4 aPos; attribute vec2 aTex; varying vec2 v;" +
                "void main(){ gl_Position = aPos; v = aTex; }"
        private const val STACK_FRAGMENT = "precision mediump float; uniform sampler2D s; varying vec2 v;" +
                "void main(){ gl_FragColor = vec4(min(texture2D(s, v).rgb, vec3(1.0)), 1.0); }"

        private const val EGL_RECORDABLE_ANDROID = 0x3142
        private const val EGL_OPENGL_ES3_BIT = 0x40
        private const val EGL_GL_COLORSPACE = 0x309D
        private const val EGL_GL_COLORSPACE_BT2020_HLG = 0x3540

        /** Debug test hooks: make the GL setup fail, use a shader that won't link, or start late. */
        @Volatile var failForTest = false
        @Volatile var badShaderForTest = false
        @Volatile var delayForTestMs = 0L
        /** Debug test hook: use the tiled 2D LUT texture even where 3D textures work. */
        @Volatile var tiledLutForTest = false
        /** Debug test hook (pbo_oom): the next still's copy-out runs out of memory once, with the
         *  pixel buffer mapped (#190). */
        @Volatile var pboOomOnceForTest = false
        /** Test hook (#229): the next still's copy-out has the pipeline released between two slices. */
        @Volatile var releaseMidCopyForTest = false

        /** A still is copied out of the pixel buffer this much per GL task, so frames are drawn
         *  between the slices (a 4K still: 17 slices of 2 MB; 4 MB took up to 22 ms on the
         *  emulator, #198). */
        const val SLICE = 2 * 1024 * 1024
        /** Debug test hook (hlg_refused, #187): the GPU is taken to tag HLG ([hlgSurfaces] true), the
         *  recorder takes HLG, and the HLG-tagged target is refused, as an EGL that lists the tag
         *  but won't make such a surface. */
        @Volatile var hlgRefusedForTest = false

        internal const val VERTEX_SHADER = "attribute vec4 aPos; attribute vec4 aTex; uniform mat4 uST; varying vec2 v;" +
                "void main(){ gl_Position = aPos; v = (uST * aTex).xy; }"

        /** The texture coordinate is high precision wherever the GPU has it: with half precision
         *  (fp16) the coordinate steps by about two texels across a 3840-wide frame, which would
         *  double pixel columns in a 4K clip (#134). Colours stay medium precision. */
        internal const val FRAGMENT_SHADER = "#extension GL_OES_EGL_image_external : require\n" +
                "#ifdef GL_FRAGMENT_PRECISION_HIGH\n" +
                "varying highp vec2 v;\n" +
                "#else\n" +
                "varying mediump vec2 v;\n" +
                "#endif\n" +
                "precision mediump float; uniform samplerExternalOES s;" +
                "void main(){ gl_FragColor = texture2D(s, v); }"

        private fun await(l: CountDownLatch, seconds: Long = 2): Boolean = try {
            l.await(seconds, TimeUnit.SECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
            false
        }

        private fun floats(f: FloatArray): FloatBuffer =
                ByteBuffer.allocateDirect(f.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer().apply { put(f).position(0) }

        private fun compile(type: Int, src: String): Int {
            val s = GLES20.glCreateShader(type)
            GLES20.glShaderSource(s, src)
            GLES20.glCompileShader(s)
            val ok = IntArray(1)
            GLES20.glGetShaderiv(s, GLES20.GL_COMPILE_STATUS, ok, 0)
            if (ok[0] == 0)
                throw RuntimeException("shader: " + GLES20.glGetShaderInfoLog(s))
            return s
        }

        private fun link(vs: Int, fs: Int): Int {
            val p = GLES20.glCreateProgram()
            GLES20.glAttachShader(p, vs)
            GLES20.glAttachShader(p, fs)
            GLES20.glLinkProgram(p)
            val ok = IntArray(1)
            GLES20.glGetProgramiv(p, GLES20.GL_LINK_STATUS, ok, 0)
            if (ok[0] == 0)
                throw RuntimeException("program link failed: " + GLES20.glGetProgramInfoLog(p))
            return p
        }

        /** Texture coordinates for the four output corners (bottom-left, bottom-right, top-left,
         *  top-right) that turn the camera image upright and crop it to the output's shape.
         *
         *  @param naturalW width of the camera image as displayed in the phone's natural
         *                  (portrait) orientation, after the camera's own transform
         *  @param rotation clockwise degrees (0/90/180/270) to turn that image to upright
         *  @param mirror   flip left-right after turning
         *  @param zoom     Reelmark's own zoom (1.3.0, #498): the centred 1/zoom of that crop
         */
        fun mapping(naturalW: Int, naturalH: Int, rotation: Int, mirror: Boolean, outW: Int, outH: Int, zoom: Float = 1f): FloatArray {
            val rot = ((rotation % 360) + 360) % 360
            val swap = rot == 90 || rot == 270
            val uw = (if (swap) naturalH else naturalW).toFloat()
            val uh = (if (swap) naturalW else naturalH).toFloat()
            val aspect = outW / outH.toFloat()
            var cw = 1f
            var ch = 1f
            if (uw / uh > aspect) cw = uh * aspect / uw else ch = uw / aspect / uh
            val z = maxOf(1f, zoom)
            cw /= z
            ch /= z
            val x0 = (1 - cw) / 2
            val y0 = (1 - ch) / 2
            val out = FloatArray(8)
            val corners = arrayOf(floatArrayOf(0f, 0f), floatArrayOf(1f, 0f), floatArrayOf(0f, 1f), floatArrayOf(1f, 1f))
            for (i in 0..3) {
                var x = x0 + corners[i][0] * cw
                val y = y0 + corners[i][1] * ch
                if (mirror) x = 1 - x
                val (nx, ny) = when (rot) {
                    90 -> 1 - y to x
                    180 -> 1 - x to 1 - y
                    270 -> y to 1 - x
                    else -> x to y
                }
                out[i * 2] = nx
                out[i * 2 + 1] = ny
            }
            return out
        }
    }
}
