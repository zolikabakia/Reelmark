package app.reelmark.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.colour.LutState
import app.reelmark.camera.colour.RmLog
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.FramePipeline
import net.sourceforge.opencamera.cameracontroller.CameraController
import net.sourceforge.opencamera.cameracontroller.CameraController2
import net.sourceforge.opencamera.preview.Preview

/** Keeps the colour pipeline in step with the settings and the lens (docs/COLOUR.md): the
 *  camera's tone curve (RM Log where it takes one), the GPU's conversion and LUT, the LUT preview
 *  drawn over the engine's picture, and what the monitoring tools measure. Off ("No LUT") it
 *  leaves everything as it was: no curve, no extra drawing, no analysis filter. UI thread. */
internal class ColourController(private val a: CineActivity) : TextureView.SurfaceTextureListener {
    /** The LUT preview: a TextureView the pipeline draws into, between the engine's picture and
     *  its overlay, the size of the preview box. */
    private class LutView(c: Context) : TextureView(c) {
        override fun onMeasure(w: Int, h: Int) {
            // asked "how big would you like to be": nothing, so the preview box gives its own size
            if (MeasureSpec.getMode(w) != MeasureSpec.EXACTLY || MeasureSpec.getMode(h) != MeasureSpec.EXACTLY)
                setMeasuredDimension(0, 0)
            else
                setMeasuredDimension(MeasureSpec.getSize(w), MeasureSpec.getSize(h))
        }
    }

    private val view = LutView(a).apply { visibility = View.GONE }
    private var target: FramePipeline.Target? = null
    private var surface: Surface? = null
    /** The LUT preview's surface texture and size while the view has one (#180). */
    private var texture: SurfaceTexture? = null
    private var texW = 0
    private var texH = 0
    /** Which LUT is wanted and loaded; loads finish in any order (#160). */
    private val state = LutState()
    private val loading = HashSet<String>()

    var plan = ColourPlan(ColourPlan.Mode.NONE, null, Lut.Interp.TETRAHEDRAL, true, ColourPlan.Source.STANDARD)
        private set

    init {
        view.surfaceTextureListener = this
    }

    /** Puts the LUT preview into the preview box, above the engine's camera view. */
    fun attach(host: ViewGroup) {
        host.addView(view, minOf(1, host.childCount))
    }

    /** The LUT the plan uses (its title). */
    fun lutTitle(): String? = plan.lutId?.let { LutLibrary.title(it) }

    /** Why the LUT modes can't be used now, or null (#164): HLG clips are recorded as the camera
     *  gives them, because the GPU can't tag a graded or log picture as anything but HLG. */
    fun blockedReason(): String? =
            if (Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)) == Formats.VideoCodec.HDR_HLG)
                "HDR (HLG) clips are recorded as the camera gives them: no look or log with HLG"
            else null

    /** Where RM Log comes from. Never waits for the lens's capability list (#181): until it has
     *  been read the GPU converts the standard picture; HLG only when the session really was
     *  built with the HLG10 profile (#163). */
    private fun source(): ColourPlan.Source {
        val caps = a.currentLens?.capsOrNull() ?: return ColourPlan.Source.STANDARD
        return when {
            Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)) == Formats.VideoCodec.HDR_HLG && caps.hlg10 &&
                    CameraController2.last_session_dynamic_range == LensCaps.HLG10 -> ColourPlan.Source.HLG
            caps.curve -> ColourPlan.Source.CURVE
            else -> ColourPlan.Source.STANDARD
        }
    }

    /** The settings or the lens changed: work the plan out again and apply it. */
    fun refresh() {
        val mode = if (blockedReason() != null) ColourPlan.Mode.NONE else ColourPlan.Mode.of(Prefs.str(Prefs.COLOUR_MODE))
        val id = Prefs.str(Prefs.LUT).takeIf { it.isNotEmpty() }
        val interp = if (Prefs.str(Prefs.LUT_INTERP) == "trilinear") Lut.Interp.TRILINEAR else Lut.Interp.TETRAHEDRAL
        val p = ColourPlan(mode, id, interp, Prefs.str(Prefs.LUT_MEASURE) != "log",
                if (mode == ColourPlan.Mode.NONE) ColourPlan.Source.STANDARD else source(),
                Prefs.bool(Prefs.LOOK_IN_PROXY),   // the proxy's own look (#212)
                app.reelmark.camera.colour.LogStrength.of(Prefs.str(Prefs.LOG_STRENGTH)))   // #301
        plan = p
        // the colour profile shown is the one the settings amount to (#301), whatever changed them
        val profile = app.reelmark.camera.colour.ColourProfile.shown(Prefs.str(Prefs.COLOUR_MODE), blockedReason() != null,
                Prefs.str(Prefs.COLOR), Prefs.str(Prefs.LOG_STRENGTH)).key   // the mode in use (#386)
        if (Prefs.str(Prefs.COLOUR_PROFILE) != profile) Prefs.put(Prefs.COLOUR_PROFILE, profile)
        CameraController2.custom_tonemap_curve = if (p.cameraCurve)
            p.strength.cameraCurve(minOf(64, a.currentLens?.capsOrNull()?.maxCurvePoints ?: 64)) else null   // at its strength (#301)
        applyToCamera()
        view.visibility = if (p.previewLut || stackShown || DigitalZoom.on) View.VISIBLE else View.GONE
        state.want(if (p.active) id else null)
        if (id != null && p.active && state.needsLoad && id !in loading)
            load(id)
        apply()
    }

    /** Reads or generates a table off the UI thread (a 65-point .cube is ~8 MB of text); only
     *  its result for the LUT wanted by then counts (#160). */
    private fun load(id: String) {
        loading += id
        val pl = a.pipelineOrNull()
        val delay = loadDelayForTestMs
        val ident = LutLibrary.identity(id)   // the file this load reads (#186)
        Thread({
            val t0 = SystemClock.uptimeMillis()
            val l = try {
                if (delay > 0) Thread.sleep(delay)
                // packed here too, in the form the GPU will take (known once the pipeline is up),
                // so the GL thread only uploads, also mid-take (#189)
                LutLibrary.load(id)?.also { if (pl != null && pl.awaitReady(10_000)) pl.prepack(it) }
            } catch (e: Throwable) {   // OutOfMemoryError included: the app carries on without it (#167)
                Log.w(TAG, "LUT $id can't be loaded", e)
                null
            }
            Log.i(TAG, "LUT $id loaded and packed in ${SystemClock.uptimeMillis() - t0} ms")
            a.ui.post {
                loading -= id
                if (LutLibrary.identity(id) != ident) {
                    // the file was deleted or replaced while it loaded: not this table (#186)
                    Log.i(TAG, "LUT $id changed while it loaded: loading it again")
                    if (state.wanted == id && plan.active) load(id)
                    return@post
                }
                if (!state.result(id, l)) {
                    Log.i(TAG, "LUT $id arrived after another was chosen: not used")
                    return@post
                }
                if (l == null) a.showToast("The LUT ${LutLibrary.title(id)} can't be read")
                apply()
            }
        }, "rm-lut").apply { priority = Thread.MIN_PRIORITY }.start()
    }

    /** [id]'s file was deleted: its table is dropped, so a new file of that name loads afresh
     *  (#186). */
    fun forget(id: String) {
        state.forget(id)
        refresh()
    }

    /** The person chose [id] again: if it failed to load before (a file then missing, or out of
     *  memory), it is tried again rather than staying 'can't be read' (#200). */
    fun retryIfFailed(id: String) {
        if (state.failedFor(id)) state.forget(id)
    }

    /** Why "Look in proxy" has no effect now, or null when it does (#212): it needs the proxy on
     *  and "Log recorded, look on screen"; with "Look recorded" the proxy has the look anyway;
     *  HLG clips have no look at all (#164). */
    fun proxyLookNote(): String? = when {
        blockedReason() != null -> "Not with HLG: HDR clips and their proxies have no look"
        !Prefs.bool(Prefs.PROXY) -> "Look in proxy takes effect when the proxy copy is on"
        plan.mode == ColourPlan.Mode.LOOK -> "With 'Look recorded' the proxy has the look anyway"
        plan.mode == ColourPlan.Mode.NONE -> "Look in proxy takes effect with 'Log recorded, look on screen'"
        else -> null
    }

    /** The wanted LUT is on the GPU now (uploaded, not just loaded). */
    fun lutUploaded(): Boolean {
        val l = state.current ?: return false
        return a.pipelineOrNull()?.uploadedLut === l
    }

    /** Why a press must not start a take now, or null (#160). [proxy]: the prepared take really
     *  has a proxy (#215). */
    fun pressRefusal(proxy: Boolean): String? = LutState.refusal(plan, state.failed, lutUploaded(), lutTitle(), proxy)

    /** The warning when only the proxy wanted a LUT that can't be read, or null (#214). */
    fun proxyWarning(proxy: Boolean): String? = LutState.proxyWarning(plan, state.failed, lutTitle(), proxy)

    /** The clip's colour note at the press: a LUT is named only when it is on the GPU (#160). */
    fun noteForPress(proxy: Boolean): String = LutState.note(plan, plan.lutId != null && lutUploaded(), lutTitle(), proxy)

    /** The camera's tone curve, now (no reopen). */
    private fun applyToCamera() {
        val cc = a.cameraControllerOrNull() ?: return
        cc.setTonemapProfile(tonemapProfile(), a.app.getVideoLogProfileStrength(), 0f)
        (cc as? CameraController2)?.reapplyReelmarkSettings()
    }

    /** The tone profile the engine should use: RM Log's curve with the plan, else the Colour
     *  setting's (standard, or the engine's flat log). */
    fun tonemapProfile(): CameraController.TonemapProfile = when {
        plan.cameraCurve -> CameraController.TonemapProfile.TONEMAPPROFILE_LOG
        app.reelmark.camera.colour.ColourProfile.cameraFlat(plan.active, Prefs.str(Prefs.COLOR)) -> CameraController.TonemapProfile.TONEMAPPROFILE_LOG
        else -> CameraController.TonemapProfile.TONEMAPPROFILE_OFF
    }

    /** A long exposure is building up: the LUT preview shows the stack (#273). */
    private var stackShown = false

    /** Shows the long exposure's stack in place of the live picture, or the picture again. */
    fun showStack(on: Boolean) {
        stackShown = on
        view.visibility = if (on || plan.previewLut || DigitalZoom.on) View.VISIBLE else View.GONE
        apply()
    }

    private fun apply() {
        val l = if (plan.active) state.current else null
        a.pipelineOrNull()?.setColour(plan.convert, l, plan.interp, plan.strength)
        ensureTarget()
        target?.let {
            it.colour = plan.active
            it.applyLut = true
            it.showStack = stackShown
            // Reelmark's own zoom shows the picture through the pipeline, cropped (1.3.0, #498)
            it.active = stackShown || (plan.previewLut && l != null) || DigitalZoom.on
        }
        Preview.preview_bitmap_filter = filterFor(plan, l)
        updateMapping()
    }

    /** Adds the LUT preview's target once both its surface and the pipeline exist, whichever
     *  came first (#180: a surface that appeared while the pipeline was starting got none). */
    private fun ensureTarget() {
        if (target != null) return
        val st = texture ?: return
        val pl = a.pipelineOrNull() ?: return
        val s = surface ?: Surface(st).also { surface = it }
        target = pl.addTarget(s, texW, texH)
        if (target != null) Log.i(TAG, "LUT preview target added (${texW}x$texH)")
    }

    /** What the analysis copy (histogram, zebra, focus peaking) and the false-colour grab go
     *  through: the conversion to RM Log, and the LUT when the look is measured. */
    private fun filterFor(p: ColourPlan, l: Lut?): Preview.BitmapFilter? {
        val withLut = if (p.analysisLut) l else null
        // the log signal at its strength; before a LUT, as RM Log's own code (#301)
        val table = if (withLut != null) ColourPlan.lutInputTable(p.convert, p.strength) else ColourPlan.convertTable(p.convert, p.strength)
        if (table == null && withLut == null) return null
        return Preview.BitmapFilter { bmp -> filter(bmp, table, withLut, p.interp) }
    }

    /** Sets the LUT preview's mapping for the current display rotation. */
    fun updateMapping() {
        val t = target ?: return
        val pl = a.pipelineOrNull() ?: return
        val sideways = (a.currentLens?.sensorOrientation ?: 90) % 180 == 90
        val nw = if (sideways) pl.inputHeight else pl.inputWidth
        val nh = if (sideways) pl.inputWidth else pl.inputHeight
        val r = a.display?.rotation ?: 0
        pl.setMapping(t, FramePipeline.mapping(nw, nh, (360 - 90 * r) % 360, false, t.width, t.height, DigitalZoom.factor))
    }

    /** Reelmark's own zoom changed (1.3.0, #498): the preview shown through the pipeline, cropped, or the
     *  camera's own picture again at 1x. */
    fun zoomChanged() {
        view.visibility = if (plan.previewLut || stackShown || DigitalZoom.on) View.VISIBLE else View.GONE
        apply()
    }

    override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
        texture = st
        texW = w
        texH = h
        apply()   // adds the target now, or when the pipeline is ready (refresh)
    }

    override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) {
        onSurfaceTextureDestroyed(st)
        onSurfaceTextureAvailable(st, w, h)
    }

    override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
        a.pipelineOrNull()?.removeTarget(target)
        target = null
        texture = null
        surface?.release()
        surface = null
        return true
    }

    override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit

    companion object {
        private const val TAG = "Reelmark"

        /** Debug builds' test hook (lut_delay_ms): every LUT load takes this much longer (#160). */
        @Volatile var loadDelayForTestMs = 0L

        /** The analysis filter's work on one bitmap (any thread). */
        fun filter(bmp: Bitmap, table: FloatArray?, lut: Lut?, interp: Lut.Interp) {
            val w = bmp.width
            val h = bmp.height
            // reused per thread, not a new frame-sized array every copy (#396)
            val px = app.reelmark.camera.ui.AnalysisRules.pixelBuffer(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            if (lut != null) lut.apply(px, interp, table)
            else if (table != null) {
                val b = tableBytes(table)
                for (i in px.indices) {
                    val p = px[i]
                    px[i] = (p and 0xFF000000.toInt()) or (b[(p shr 16) and 0xFF] shl 16) or (b[(p shr 8) and 0xFF] shl 8) or b[p and 0xFF]
                }
            }
            bmp.setPixels(px, 0, w, 0, 0, w, h)
        }

        /** The table as 0..255 codes, worked out once per table (#396). */
        /** The last table and its codes, together (both analysis threads may use it). */
        private class Codes(val table: FloatArray, val bytes: IntArray)
        @Volatile private var lastCodes: Codes? = null

        private fun tableBytes(table: FloatArray): IntArray {
            lastCodes?.takeIf { it.table === table }?.let { return it.bytes }
            val b = IntArray(256) { (table[it].coerceIn(0f, 1f) * 255f + 0.5f).toInt() }
            lastCodes = Codes(table, b)
            return b
        }
    }
}
