package app.reelmark.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Insets
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.media.MediaRecorder
import android.media.ToneGenerator
import android.net.Uri
import android.os.BatteryManager
import android.os.Bundle
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.SystemClock
import android.util.Log
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.OrientationEventListener
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.os.Build
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.rec.TestPictures
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.StillWriter
import app.reelmark.camera.colour.ColourProfile
import app.reelmark.camera.rec.SurfaceTags
import app.reelmark.camera.ui.AnalysisRules
import app.reelmark.camera.ui.GlyphTurn
import app.reelmark.camera.ui.Hud
import app.reelmark.camera.ui.Icons
import app.reelmark.camera.ui.OverlayDrawer
import app.reelmark.camera.ui.PreviewHost
import net.sourceforge.opencamera.BuildConfig
import net.sourceforge.opencamera.cameracontroller.CameraController2
import net.sourceforge.opencamera.preview.Preview
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Reelmark's one activity: the camera screen, with the Media and Settings screens as tabs.
 *
 *  Rotation is handled here (configChanges in the manifest): the views stay, only their
 *  positions change, so the camera keeps running through a turn of the phone.
 */
class CineActivity : Activity(), CineAppInterface.Listener {
    // ---- state shared with the engine bridge and the panels ----
    internal lateinit var lenses: LensCatalog
    internal var currentLens: LensCatalog.Lens? = null
    internal lateinit var preview: Preview
    internal lateinit var app: CineAppInterface
    internal val ui = Handler(Looper.getMainLooper())

    // ---- views ----
    private lateinit var root: Root
    internal lateinit var previewHost: FrameLayout
    internal lateinit var timecode: Hud.Timecode
    internal lateinit var readouts: Hud.ReadoutStrip
    private lateinit var readoutsRight: Hud.ReadoutStrip
    private lateinit var histogram: Hud.Histogram
    private lateinit var meters: Hud.Meters
    private lateinit var storage: Hud.Storage
    private lateinit var record: Hud.RecordButton
    private lateinit var rotateBtn: Hud.RoundButton
    private lateinit var hideBtn: Hud.RoundButton
    private lateinit var pauseBtn: Hud.RoundButton
    private lateinit var tools: Hud.IconBar
    internal lateinit var tabs: Hud.TabBar

    /** Sideways, the strip under a side inset (3-button navigation, a cutout): the tab bar's
     *  background only, the tabs themselves stay out of it (#363). */
    private lateinit var tabInset: View
    /** The side panels' backings sideways (1.2.0, #479): the left column or the strips, and the
     *  control column. */
    private lateinit var infoBack: Hud.Backing
    private lateinit var infoBack2: Hud.Backing
    private lateinit var ctrlBack: Hud.Backing
    private lateinit var zoomPill: Hud.ZoomPill
    private lateinit var tabBack: Hud.Backing
    private lateinit var battery: TextView
    private lateinit var resBadge: TextView
    private lateinit var toast: TextView
    internal lateinit var panel: ControlPanel
    internal var media: MediaScreen? = null
    internal var settings: SettingsScreen? = null
    private var slate: SlateScreen? = null
    private var onboarding: OnboardingScreen? = null
    private val overlay = OverlayDrawer()
    private lateinit var audio: AudioMeter
    private lateinit var pipeline: FramePipeline
    internal lateinit var recorder: ClipRecorder
    internal lateinit var colour: ColourController
    internal val stills = Stills(this)
    /** The Photo mode (#273). */
    internal val photo = PhotoMode(this)

    internal fun pipelineOrNull(): FramePipeline? = if (::pipeline.isInitialized) pipeline else null

    /** Whether the camera session feeds this screen's pipeline (a long exposure needs it). */
    internal fun sessionFeedsPipeline() = ::pipeline.isInitialized && sessionUsesPipeline()

    internal fun cameraControllerOrNull() = if (::preview.isInitialized) preview.cameraController else null

    private var tab = TAB_CAMERA
    private var landscape = false
    private var resumed = false
    private var lastClipMs = 0L
    /** For the record test: parts saved by roll-over in the current take, frames the last take got. */
    internal var partsSaved = 0
    internal var lastClipFrames = 0L
    /** The slate at the press of the take being recorded (#106). */
    private var pressSlate: JSONObject? = null

    /** (A take not started by a press is unusual; it gets the slate as it is now.) */
    private fun takeSlate(): JSONObject = pressSlate ?: SlateScreen.snapshot().also { pressSlate = it }
    /** The last take's notes, as written to its files (record test, #214, #215). */
    internal val takeNotes: JSONObject? get() = pressSlate

    private var warnDrop = false
    private var barInsets: Insets = Insets.NONE
    private var tone: ToneGenerator? = null
    internal var startUptime = 0L
    private var firstFrameLogged = false

    /** The camera may use this screen's pipeline surface only while the screen is in front: an
     *  old screen closing after a quick relaunch must not leave its surface to the new one (#77). */
    private fun publishPipelineSurface() {
        // the Photo mode's still sessions take the camera's still and RAW streams instead (#273):
        // the engine builds a session with its JPEG reader only when no pipeline surface is given;
        // and no direct take's surface either (#331)
        if (!photo.wantsVideoSession()) {
            withdrawPipelineSurface()
            val s = CameraController2.extra_video_surface
            if (s != null && !TakeKind.keepsExtraSurface(s === pipeline.inputSurface, s === ownDirectSurface, directNow, false))
                dropDirect("the Photo session")
            return
        }
        // a direct take's own surface stays the session's extra output (#261)
        if (directNow) return
        if (pipeline.isOk) {
            CameraController2.extra_video_surface = pipeline.inputSurface
            Log.i(TAG, "pipeline surface " + Integer.toHexString(System.identityHashCode(pipeline.inputSurface)) + " published")
        }
    }

    private fun withdrawPipelineSurface() {
        if (CameraController2.extra_video_surface === pipeline.inputSurface)
            CameraController2.extra_video_surface = null
    }

    /** Whether the camera's current session sends frames to THIS screen's pipeline (not merely
     *  to some surface, #77). */
    private fun sessionUsesPipeline(): Boolean {
        val used = CameraController2.last_session_extra
        return used != null && used === pipeline.inputSurface
    }

    private val startLocation = Runnable {
        if (resumed)
            app.startLocation()
    }

    /** Settings were replaced as a whole (start-up, preset, Reset): bring them within the
     *  current lens's limits and re-apply everything that depends on them (#80). Returns true if
     *  the frame rate had to change (the camera must then be reopened). */
    internal fun settingsReplaced(): Boolean {
        val fpsChanged = LensLimits.clampToLens(currentLens)
        keepCurrentLens()
        applyLensOutputs()
        applyTint()
        if (::audio.isInitialized)
            restartAudio()
        updateTone()
        // 'Save location' may have changed with the settings (Reset turns it on, #123)
        if (::app.isInitialized && resumed) {
            if (Prefs.bool(Prefs.SAVE_LOCATION)) app.startLocation() else app.stopLocation()
        }
        return fpsChanged
    }

    private fun saveLensId(l: LensCatalog.Lens) =
            Prefs.edit().putInt(Prefs.CAMERA_ID, l.cameraIndex).putString(Prefs.PHYSICAL_ID, l.physicalId ?: "")

    /** Settings replaced (Reset, a preset): the lens in use stays the lens in use, now and at the
     *  next start (#251); saved at once, before a bit-depth rebuild can read the settings. */
    internal fun keepCurrentLens() {
        currentLens?.let { saveLensId(it).apply() }
    }

    // Android equivalents of the desktop --screenshot / --self-test options (intent extras)
    private var screenshotPath: String? = null
    private var selfTestPath: String? = null
    private var recordTestPath: String? = null
    private var photoTestPath: String? = null
    internal var testHoldMs = 2500L
    /** Record test: a pause this long a third of the way into the take (0.5.1). */
    internal var testPauseMs = 0L
    internal var testPauses = 1
    internal var testLutDeleteMidTake = false
    internal var testDoublePress = false
    internal var testProxyOnAtPress = false
    internal var testProxyRace = false
    private var a11yClickMediaForTest = false
    private var a11yRulerStepForTest = false
    private var a11ySlateTakeForTest = false
    private var reopenOnceForTest = false
    /** Record test: also take a still half way through (the still_format extra). */
    internal var testStills = 0
    /** The reason the last press was refused (record test, #160). */
    internal var lastPressRefusal = ""
    private var testLens = -1
    private var testMainLens = false
    private var testResolution = 0

    internal val cells = Array(CELL_LABELS.size) { Hud.ReadoutStrip.Cell(CELL_LABELS[it]) }

    override fun onCreate(savedInstanceState: Bundle?) {
        startUptime = SystemClock.uptimeMillis()
        startTrace.clear()
        mark("process to onCreate", android.os.Process.getStartUptimeMillis())
        // the lens list (every camera's characteristics, 60-110 ms on the emulator) is read on its
        // own thread from the first moment, while the settings, theme and views are made; it is
        // waited for only where the lens to open is chosen (0.5.2, real-phone run 3's cold start)
        val lensList = java.util.concurrent.FutureTask { LensCatalog(applicationContext) }
        Thread(lensList, "rm-lenses").start()
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
        Theme.init(this)
        mark("super, theme")
        Prefs.init(this)
        mark("settings read")
        // how long HEIC and AVIF take here, so a format too slow on this phone is greyed out (0.5.2)
        StillWriter.timing = StillSpeed::record
        // the look chosen in Settings (B13), before any view is made
        Theme.applyLook(Prefs.str(Prefs.ACCENT_COLOR), Prefs.str(Prefs.OVERLAY_OPACITY).toIntOrNull() ?: 70,
                Prefs.str(Prefs.UI_STYLE) == "retro", Prefs.str(Prefs.THEME))   // the retro style (#300), the theme (1.4.0, #533)
        ClipNotes.init(this)
        mark("look, notes")
        readTestExtras(intent, savedInstanceState)
        mark("test extras")
        // a test launch's ui_style (#300): the look again, still before any view is made
        if (BuildConfig.DEBUG && ((Prefs.str(Prefs.UI_STYLE) == "retro") != Theme.retro || Prefs.str(Prefs.THEME) != Theme.palette.key))
            Theme.applyLook(Prefs.str(Prefs.ACCENT_COLOR), Prefs.str(Prefs.OVERLAY_OPACITY).toIntOrNull() ?: 70,
                    Prefs.str(Prefs.UI_STYLE) == "retro", Prefs.str(Prefs.THEME))
        // read the phone's encoder list in the background, not at camera-ready (#87)
        // the encoder list too, so the first prepare never builds it on the UI thread (#217); once
        // it is ready, a codec decision waiting for it is made (prepareRecorder)
        Thread({
            if (encoderDelayForTestMs > 0) SystemClock.sleep(encoderDelayForTestMs)   // test hook (#226, #227)
            ClipRecorder.encoderList()
            ui.post { encoderListReady() }
        }, "rm-codecs").apply {
            priority = Thread.MIN_PRIORITY   // never competes with opening the camera
            start()
        }
        mark("codec thread")
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.setDecorFitsSystemWindows(false)
        window.attributes = window.attributes.apply { rotationAnimation = WindowManager.LayoutParams.ROTATION_ANIMATION_SEAMLESS }

        // the recording pipeline's input must exist before the camera session is built
        // 10-bit and HDR clips need 10-bit GL surfaces (chosen once here; a change of codec
        // between 8 and 10 bits rebuilds the screen)
        // ...as the clip will really be recorded, as last found for this codec setting (#204), else
        // as the codec setting says
        val codecNow = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC))
        pipelineTenBit = codecNow.tenBit && Prefs.sp.getBoolean(tenBitKey(codecNow.key), true)
        pipeline = FramePipeline(pipelineTenBit)
        mark("window, pipeline object")
        LutLibrary.init(this)
        mark("LUT library")
        colour = ColourController(this)
        mark("colour controller")
        pipeline.start {
            ui.post {
                if (!pipeline.isOk) {
                    // no GPU pipeline: recording reports it instead of crashing (#61); a test that
                    // waited for the pipeline runs now and reports that (#235)
                    if (cameraOpen()) startTestsIfDue()
                    return@post
                }
                if (resumed)
                    publishPipelineSurface()
                if (::colour.isInitialized)
                    colour.refresh()   // the colour pipeline's state reaches the GL thread now
                // the camera was quicker: its session doesn't use this pipeline, so build it once more
                if (::preview.isInitialized && preview.cameraController != null && !sessionUsesPipeline() && photo.wantsVideoSession() && !directTake()) {
                    Log.i(TAG, "recording pipeline ready after the camera; rebuilding the session")
                    // the rebuilt session's set-up starts a waiting test (#235); if no rebuild is
                    // allowed any more, it starts now
                    if (!rebuildForPipeline() && cameraOpen()) startTestsIfDue()
                } else {
                    prepareRecorder()   // now that the pipeline exists; quietly (#85)
                    if (cameraOpen()) startTestsIfDue()   // a test that waited for the pipeline (#235)
                }
            }
        }
        recorder = ClipRecorder(this, pipeline, recListener, ui)
        // a direct take: the camera feeds its encoder's surface only while it records (#261)
        recorder.directFeed = { on -> (cameraControllerOrNull() as? CameraController2)?.setExtraSurfaceLive(on) == true }
        mark("pipeline start, recorder")

        lenses = lensList.get()
        // the stored lens; none stored (a fresh install): the main back lens; stored but not found:
        // the main lens, never the widest (#240, #254)
        currentLens = LensCatalog.toOpen(lenses.all(), Prefs.integer(Prefs.CAMERA_ID), Prefs.str(Prefs.PHYSICAL_ID))
        for (l in lenses.all())
            Log.i(TAG, "lens " + l + if (l === currentLens) "  <- selected" else "")
        // each lens's full capability list, read off the UI thread while the camera opens (the
        // lens in use first); the start never waits for it
        Thread({
            val t0 = SystemClock.uptimeMillis()
            (listOfNotNull(currentLens) + lenses.all()).forEach { it.caps }
            Log.i(TAG, "lens capabilities read in ${SystemClock.uptimeMillis() - t0} ms")
        }, "rm-caps").apply { priority = Thread.MIN_PRIORITY }.start()
        // a new screen opens its camera afresh: no keys from an older screen's camera (#184)
        CameraController2.extra_request_keys.clear()
        // ...and no direct take's surface or flags from an older screen (#332): its recorder is gone
        if (CameraController2.extra_is_direct || !CameraController2.extra_surface_live) {
            if (CameraController2.extra_is_direct) CameraController2.extra_video_surface = null
            CameraController2.extra_is_direct = false
            CameraController2.extra_surface_live = true
            Log.i(TAG, "a direct take's flags left by an older screen were reset (#332)")
        }
        mark("lens list (waited)")
        settingsReplaced()   // saved settings may predate this lens's limits (#80)
        mark("settings checked")

        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        orientation = object : OrientationEventListener(this) {
            override fun onOrientationChanged(deg: Int) {
                if (deg == ORIENTATION_UNKNOWN)
                    return
                // hysteresis, and no skipped jumps (a flip between landscape sides counts, #76)
                val upright = heldUpright()
                val was = deviceOrientation
                deviceOrientation = OrientationMath.next(deviceOrientation, deg)
                // the clip's shape and the controls' turn change in one step (1.4.0, #537: posted apart, the screen
                // could be laid out between them, the picture taking the new shape in the old layout and shrinking
                // for a frame before it grew back)
                val shapeChanged = heldUpright() != upright
                if (shapeChanged || deviceOrientation != was) ui.post {
                    if (shapeChanged) clipShapeChanged()
                    updateGlyphTurn()   // labels turn with the phone (#413)
                }
                // a direct take's tag follows every quarter turn, both landscape sides too (#334)
                if (deviceOrientation != was && directNow) ui.post { directTurnCheck() }
            }
        }
        buildViews()
        mark("views built")
        setContentView(root)
        applySystemBars()
        mark("content view")

        app = CineAppInterface(this, this)
        preview = Preview(app, previewHost)
        mark("engine preview")
        colour.attach(previewHost)   // the LUT preview, above the engine's picture, below its overlay
        overlay.attach(preview)
        refreshRecLockMark()   // the recording direction lock's mark (1.4.0, #536)
        audio = AudioMeter({ l, r -> onMeterLevels(l, r) })
        // the meter source's offset from the recording's, as the source check kept it (1.4.4, #565)
        AudioMeter.sourceOffsetDb = { m, rec -> Prefs.flt(MeterChain.offsetKey(m, rec)) }
        SettingsScreen.applyOrientationLock(this)
        SettingsScreen.applyPreviewTransform(this)

        if (!hasCameraPermission() || !Prefs.bool(Prefs.ONBOARDED))
            showOnboarding()
        // the torch, the AE lock and a long press's AE/AF lock never come back by themselves at
        // start (0.5.1, real-phone run 2: a lock kept every later take dark)
        StartRules.clearLocks().takeIf { it.isNotEmpty() }?.let { Log.i(TAG, "cleared at start: ${it.joinToString()}") }
        colour.refresh()
        refreshAll()
        mark("first refresh")
        // back to the tab a rebuild left (0.5.1)
        savedInstanceState?.let { st ->
            val t = st.getInt(STATE_TAB, TAB_CAMERA)
            if (t != TAB_CAMERA) {
                showTab(t)
                if (t == TAB_SETTINGS) settings?.let {
                    it.panelShown = SettingsScreen.Panel.entries.getOrElse(st.getInt(STATE_SETTINGS_PANEL, 0)) { SettingsScreen.Panel.VIDEO }
                    it.scrollY = st.getInt(STATE_SETTINGS_Y, 0)
                }
                Log.i(TAG, "screen rebuilt: back to tab $t")
            }
        }
        logStart("onCreate")
        // the first frame drawn: where a cold start's 'TotalTime' ends (0.5.2)
        root.viewTreeObserver.addOnDrawListener(firstDraw)
    }

    /** Cold start phases (0.5.2, real-phone run 3: TotalTime 1.2-1.3 s): name and the uptime it ended. */
    private val startTrace = ArrayList<Pair<String, Long>>()

    private fun mark(name: String, at: Long = SystemClock.uptimeMillis()) {
        startTrace += name to at
    }

    /** Logs the phases so far ("start: ... "), each with its own time. */
    private fun logStart(upTo: String) {
        if (startTrace.isEmpty()) return
        val sb = StringBuilder("start to $upTo: ")
        var last = startTrace[0].second
        sb.append("${startTrace[0].first} ${startUptime - last} ms")
        last = startUptime
        for ((name, at) in startTrace.drop(1)) {
            sb.append(", $name ${at - last}")
            last = at
        }
        sb.append("; ${SystemClock.uptimeMillis() - startUptime} ms after onCreate began")
        Log.i(TAG, sb.toString())
    }

    private val firstDraw = object : android.view.ViewTreeObserver.OnDrawListener {
        var done = false
        override fun onDraw() {
            if (done) return
            done = true
            mark("layout and first draw")
            logStart("first frame")
            ui.post { root.viewTreeObserver.removeOnDrawListener(this) }
        }
    }

    /** Whether the pipeline was built with 10-bit surfaces (see onCreate). */
    private var pipelineTenBit = false

    /** The app is rebuilding this screen for the other bit depth: nothing more is started here (#204). */
    private var rebuilding = false

    /** A codec decision waited for the encoder list: made once rm-codecs has built it (#217). */
    private var codecDecisionWaiting = false

    /** The encoder list is built (rm-codecs): the codec decision that waited for it is made, the
     *  clip prepared, and a test that waited for that starts (#226, #227). */
    private fun encoderListReady() {
        if (!codecDecisionWaiting)
            return
        codecDecisionWaiting = false
        Log.i(TAG, "encoder list ready: the codec decision is made now (#226)")
        prepareRecorder()
        if (cameraOpen()) startTestsIfDue()
    }

    /** Starts a test asked for at launch once nothing can rebuild the screen or the session under
     *  it any more (TestGate, #227, #235); otherwise it waits, and is started from the call that
     *  ends the wait (encoder list ready, pipeline ready, or the next camera set-up). */
    private fun startTestsIfDue() {
        if (TestGate.canStart(rebuilding, codecDecisionWaiting, pipeline.isOk, pipeline.isFailed, cameraOpen())) {
            startTests()
            return
        }
        if (screenshotPath != null || selfTestPath != null || recordTestPath != null)
            Log.i(TAG, "test waits: " + when {
                rebuilding -> "the screen is being rebuilt (#204)"
                codecDecisionWaiting -> "the codec decision (#227)"
                !cameraOpen() -> "the camera is being reopened (#243)"
                else -> "the recording pipeline is still starting (#235)"
            })
    }

    /** The codec setting changed: a change between 8 and 10 bits needs a new pipeline. */
    internal fun codecChanged() {
        if (rebuildIfBitDepthChanged())
            return
        applyLensOutputs()
        colour.refresh()   // HLG turns the LUT modes off, and back on when it is left (#164)
        preview.reopenCamera()
    }

    /** Rebuilds the screen when the clip needs GL surfaces of the other bit depth; the one check
     *  for a codec choice, a preset, Reset (#161) and a clip the 10-bit encoder can't take (#204).
     *  The bit depth follows the codec that will really be recorded. True if it did. */
    internal fun rebuildIfBitDepthChanged(): Boolean {
        val codec = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC))
        // with the camera and the pipeline up the real clip is known (and kept for the next start);
        // before, the setting and what was found for it last time decide
        // (an 8-bit codec is always 8-bit: no encoder list read on the UI thread for it)
        // The encoder list is built on rm-codecs, never here on the UI thread (#217): until it is
        // ready the saved decision stands, and the check is made again once it is
        val enc = ClipRecorder.encoderListOrNull()
        val ready = cameraOpen() && pipeline.isOk && codec.tenBit
        if (ready && enc == null) {
            codecDecisionWaiting = true
            Log.i(TAG, "encoder list not built yet: the saved bit depth stands and nothing is prepared until it is (#217, #226)")
        }
        val known = ready && enc != null
        val want = if (known && enc != null) recordedCodec(recordSpec(), enc)?.tenBit == true
        else codec.tenBit && Prefs.sp.getBoolean(tenBitKey(codec.key), true)
        if (known && codec.tenBit) Prefs.put(tenBitKey(codec.key), want)
        if (want == pipelineTenBit)
            return false
        rebuilding = true
        // a test running now goes on in the rebuilt screen
        if (recordTestPath != null || selfTestPath != null) carriedExtras = testExtras
        Log.i(TAG, "8/10-bit change: rebuilding the screen for ${if (want) 10 else 8}-bit GL surfaces (${codec.title} wanted)")
        recreate()
        return true
    }

    /** What a clip of [s] will really be recorded as (#204, #205): the same rule as the
     *  recorder, with what the GPU and the lens really offer. */
    private fun recordedCodec(s: ClipRecorder.Spec, enc: List<Formats.Encoder>): Formats.VideoCodec? {
        val l = currentLens
        val hlgLens = s.codec == Formats.VideoCodec.HDR_HLG && l != null && l.hlg10 &&
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && ClipRecorder.hlgProfile(l.cameraId) != null
        return Formats.recorded(s.codec, enc, Build.VERSION.SDK_INT, s.width, s.height, s.fps, hlgLens,
                pipeline.hlgSurfaces && !ClipRecorder.hlgSurfaceRefused, pipeline.tenBitAvailable)
    }

    /** Before a clip is prepared: GL surfaces of the clip's real bit depth (#204), and HLG10 asked
     *  of the camera only when an HLG clip will really be recorded (#205). True if the screen is
     *  being rebuilt or the camera reopened for it (the clip is prepared after that). */
    private fun matchRecordedCodec(): Boolean {
        if (rebuildIfBitDepthChanged())
            return true
        if (reopenOnceForTest) {
            // test hook (#243): the first prepare reopens the camera, as HLG10 asked for does
            reopenOnceForTest = false
            Log.i(TAG, "the camera is reopened for the codec (test, #243)")
            recorder.unprepare()
            preview.reopenCamera()
            return true
        }
        // a 10-bit or HLG codec is decided from the encoder list, built on rm-codecs (#217): until
        // it is, nothing is prepared (a clip prepared now could have the wrong bit depth or dynamic
        // range, #226); a press is refused meanwhile, and the rm-codecs post prepares
        val codec = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC))
        val enc = ClipRecorder.encoderListOrNull()
        if (!Formats.prepareNow(codec, enc != null)) {
            if (!codecDecisionWaiting) Log.i(TAG, "codec decision waits for the encoder list: nothing prepared yet (#226)")
            codecDecisionWaiting = true
            return true
        }
        // only the HLG codec can need HLG10
        val hlgCodec = codec == Formats.VideoCodec.HDR_HLG
        val real = if (hlgCodec && enc != null) recordedCodec(recordSpec(), enc) else null
        val range = if (forceHlgProfileForTest || real == Formats.VideoCodec.HDR_HLG) LensCaps.HLG10 else 0L
        if (range == CameraController2.dynamic_range_profile)
            return false
        Log.i(TAG, "the camera's dynamic range now follows the recorded codec (${real?.title ?: "none"}): $range; reopening")
        CameraController2.dynamic_range_profile = range
        recorder.unprepare()
        preview.reopenCamera()
        return true
    }

    /** The camera-processing settings (and torch, exposure lock) as request keys: only values
     *  this lens lists; "" leaves the camera's own choice (ISSUES #157). Applied at once. */
    internal fun applyRequestKeys() {
        val caps = currentLens?.caps ?: LensCaps.EMPTY
        val keys = CameraController2.extra_request_keys
        keys.clear()
        fun mode(pref: String, kind: LensCaps.Kind, key: android.hardware.camera2.CaptureRequest.Key<Int>) {
            val v = Prefs.str(pref).toIntOrNull() ?: return
            if (v in caps.modesOf(kind)) keys[key] = v
        }
        mode(Prefs.NOISE_MODE, LensCaps.Kind.NOISE, android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE)
        mode(Prefs.EDGE_MODE, LensCaps.Kind.EDGE, android.hardware.camera2.CaptureRequest.EDGE_MODE)
        mode(Prefs.OIS_MODE, LensCaps.Kind.OIS, android.hardware.camera2.CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE)
        mode(Prefs.ABERRATION_MODE, LensCaps.Kind.ABERRATION, android.hardware.camera2.CaptureRequest.COLOR_CORRECTION_ABERRATION_MODE)
        // a tone-curve quality only while no curve is in use (RM Log or the flat profile are curves)
        if (colour.tonemapProfile() == net.sourceforge.opencamera.cameracontroller.CameraController.TonemapProfile.TONEMAPPROFILE_OFF)
            mode(Prefs.TONEMAP_MODE, LensCaps.Kind.TONEMAP, android.hardware.camera2.CaptureRequest.TONEMAP_MODE)
        if (Prefs.bool(Prefs.STAB) && Prefs.bool(Prefs.STAB_PREVIEW) && 2 in caps.videoStabModes)
            keys[android.hardware.camera2.CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE] = 2
        if (Prefs.bool(Prefs.TORCH) && caps.flash)
            keys[android.hardware.camera2.CaptureRequest.FLASH_MODE] = android.hardware.camera2.CaptureRequest.FLASH_MODE_TORCH
        if (Prefs.bool(Prefs.AE_LOCK) && caps.aeLock)
            keys[android.hardware.camera2.CaptureRequest.CONTROL_AE_LOCK] = true
        // with the lens-distortion correction requested, under this tag, for the phone run's log (#231)
        Log.i(TAG, "request keys for ${currentLens?.describe()}: " + keys.entries.joinToString { "${it.key.name}=${it.value}" }.ifEmpty { "none" } +
                "; lens correction: " + LensCatalog.correctionName(CameraController2.distortion_correction_mode))
        (preview.cameraController as? CameraController2)?.reapplyReelmarkSettings()
    }

    /** Test hooks: debug builds only, and only plain file names inside the app's own folder, so
     *  no other app can make a release Reelmark record or overwrite files (#68). */
    private fun readTestExtras(intent: Intent?, savedInstanceState: Bundle?) {
        // ...and only on a fresh start: when Android rebuilds the screen (density change) it
        // replays the old launch, which must not run a test again.
        // Reopening from Recents replays the original launch: no hooks then either (#104).
        val fromHistory = intent != null && intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0
        // failure hooks are static: every fresh launch turns them all off first, also one from
        // Recents that reads none (#116), so one test run never leaks into the next
        // ...on every creation of the screen: a Recents relaunch under 'Don't keep activities'
        // brings saved state without the from-history flag, so no condition can tell it from a
        // rebuild; no test needs the hooks to outlive one (#116, #137)
        resetTestHooks()
        // A test name runs once: Recents can replay the launch that started a test without any
        // flag saying so (under 'Don't keep activities', #137), so a name already run is ignored.
        // rectest.py and the launcher give every run a new name.
        val testName = intent?.run { getStringExtra("record_test") ?: getStringExtra("self_test") ?: getStringExtra("photo_test") ?: getStringExtra("screen_tour") ?: getStringExtra("screenshot") }
        val replay = testName != null && !firstRunOf(testName)
        if (replay)
            Log.i(TAG, "test '$testName' already ran: this launch is a replay, ignored")
        // a test that was running when the app rebuilt its own screen for the other bit depth
        // goes on here with its whole configuration: hold time, stills, hooks (#204, #216)
        carriedExtras?.let { extras ->
            carriedExtras = null
            if (BuildConfig.DEBUG && savedInstanceState != null) {
                testExtras = extras
                applyTestExtras(Intent().putExtras(extras))
                Log.i(TAG, "test carried into the screen rebuilt for the other bit depth (${extras.keySet().size} extras)")
                return
            }
        }
        if (intent == null || !BuildConfig.DEBUG || savedInstanceState != null || fromHistory || replay)
            return
        // a fresh test launch finds out afresh whether the GPU takes HLG (never a rebuild, #213)
        if (testName != null) ClipRecorder.hlgSurfaceRefused = false
        // kept, so a rebuild of this screen by the app can carry the whole test over (#216)
        testExtras = intent.extras?.let { Bundle(it) }
        applyTestExtras(intent)
        intent.replaceExtras(null as Bundle?)   // read once: never replayed
    }

    /** This launch's test extras, kept for a rebuild of the screen by the app (#216). */
    private var testExtras: Bundle? = null

    /** Reads a test launch's extras: the test, its hooks and its settings. */
    private fun applyTestExtras(intent: Intent) {
        screenshotPath = plainName(intent.getStringExtra("screenshot"))
        selfTestPath = plainName(intent.getStringExtra("self_test"))
        recordTestPath = plainName(intent.getStringExtra("record_test"))
        photoTestPath = plainName(intent.getStringExtra("photo_test"))
        // the screen tour (0.5.1): every screen and main panel, a screenshot each
        tourTag = plainName(intent.getStringExtra("screen_tour"))
        // debug (1.2.1, #481): every panel opened in turn, a screenshot of each (panel_tour <tag>)
        if (BuildConfig.DEBUG) plainName(intent.getStringExtra("panel_tour"))?.let { t -> ui.postDelayed({ startPanelTour(t) }, 6000) }
        // ...with a message shown over each open panel (1.2.2, #486, #487: where a message lies sideways)
        if (BuildConfig.DEBUG) panelTourToast = intent.getStringExtra("panel_tour_toast")
        // debug (1.3.0, #497): the monitoring tools panel opened and its chips tapped in this order (0 false colour,
        // 1 safe area, 2 guides, 3 grid, 4 peaking, 5 zebra, 6 level), a screenshot after each: tools_<n>.png
        if (BuildConfig.DEBUG) intent.getStringExtra("tools_taps")?.let { s ->
            val taps = s.split(",").mapNotNull { it.trim().toIntOrNull() }
            ui.postDelayed({ startToolTaps(taps) }, 6000)
        }
        // debug (1.3.0, #504): a message shown 6 s after the start, with no panel open, and a screenshot: toast_test.png
        if (BuildConfig.DEBUG) intent.getStringExtra("toast_test")?.let { msg ->
            ui.postDelayed({
                showToast(msg)
                ui.postDelayed({ saveScreenshot("toast_test.png", null) }, 500)
            }, 6000)
        }
        // debug (1.4.4, #565): a take with no second reader beside the recorder (to compare its sound with one that had it),
        // and the meter's source read side by side with the recording's, their offset kept for the meter
        if (BuildConfig.DEBUG) testTakeReaderOff = intent.hasExtra("take_reader") && !intent.getBooleanExtra("take_reader", true)
        if (BuildConfig.DEBUG && intent.getBooleanExtra("meter_source_check", false)) ui.postDelayed({ meterSourceCheck() }, 4000)
        // debug (1.3.0, #500): AE/AF lock in the middle of the picture 5 s after the start
        if (BuildConfig.DEBUG && intent.getBooleanExtra("aeaf_lock_test", false))
            ui.postDelayed({ lockAeAf(previewHost.width / 2f, previewHost.height / 2f) }, 5000)
        // timing benches at the test phone's picture sizes (0.5.2): hdr | heic | avif, logged
        intent.getStringExtra("bench")?.let { Bench.start(it) }
        // any launch: Media opened on a list (all, clips, photos), and the newest photo deleted (#302)
        intent.getStringExtra("media_filter")?.let { f ->
            ui.postDelayed({
                showTab(TAB_MEDIA)
                media?.showForTest(MediaItems.Filter.entries.firstOrNull { it.name.equals(f, true) } ?: MediaItems.Filter.ALL)
            }, 2500)
        }
        if (intent.getBooleanExtra("media_delete_photo", false)) ui.postDelayed({ showTab(TAB_MEDIA); media?.deleteNewestPhotoForTest() }, 4000)
        if (intent.getBooleanExtra("media_delete_clip", false)) ui.postDelayed({ showTab(TAB_MEDIA); media?.deleteNewestClipForTest() }, 4000)
        // any launch: Media's viewer on the newest clip | webm | proxy | photo | pair (#408)
        intent.getStringExtra("media_view")?.let { k -> ui.postDelayed({ showTab(TAB_MEDIA); media?.viewForTest(k) }, 3000) }
        // any launch: focus assist as the engine did it before 1.1.0 (the #298 measurement)
        OverlayDrawer.enginePeakingForTest = intent.getBooleanExtra("engine_peaking", false)
        // any launch: the picture tools on (the rest off), e.g. "peak" or "peak,zebra" (the #298 measurement)
        intent.getStringExtra("tools")?.let { list ->
            val on = list.split(',').map { it.trim() }.toSet()
            Prefs.put(Prefs.T_PEAK, "peak" in on)
            Prefs.put(Prefs.T_ZEBRA, "zebra" in on)
            Prefs.put(Prefs.T_FALSE, "false" in on)
            intent.getStringExtra("peak_sens")?.toIntOrNull()?.let { Prefs.put(Prefs.PEAK_SENS, it) }
        }
        // any launch: the preview layout (fit | bars | fill) and the style (modern | retro) (#300); read
        // before the screen is built, so the style applies from the first frame
        intent.getStringExtra("preview_layout")?.let { Prefs.put(Prefs.PREVIEW_LAYOUT, ControlRules.PreviewLayout.of(it).key) }
        intent.getStringExtra("ui_style")?.let { Prefs.put(Prefs.UI_STYLE, if (it == "retro") "retro" else "modern") }
        // any launch (the desktop launcher's checks): the first-run screen counts as seen, so a
        // fresh install with its permissions granted (adb install -g) goes straight to the camera
        if (intent.getBooleanExtra("skip_onboarding", false) && hasCameraPermission()) Prefs.put(Prefs.ONBOARDED, true)
        // any launch (debug): the tap action (off | focus | focus_exposure | shutter | hide_ui |
        // exposure), for the #454 check
        if (BuildConfig.DEBUG) intent.getStringExtra("tap_action")?.let { Prefs.put(Prefs.TAP_ACTION, TouchRules.Tap.of(it).key) }
        // any launch (debug): a .cube in the app's files imported and put in use (1.1.8, #470)
        if (BuildConfig.DEBUG) intent.getStringExtra("lut_import_file")?.let { name ->
            val f = java.io.File(getExternalFilesDir(null), plainName(name) ?: "")
            ui.postDelayed({   // once the LUT folder is ready
                Thread({
                    val msg = LutLibrary.import(this, android.net.Uri.fromFile(f)) { id -> Prefs.put(Prefs.LUT, id); Log.i(TAG, "test LUT imported: $id") }
                    Log.i(TAG, "test LUT import: $msg")
                }, "rm-lut-test").start()
            }, 3000)
        }
        // any launch (debug): an HLG take's proxy and stills converted even on this SDR session (1.1.8,
        // #471), and a check of the GPU's conversion against Transfer.hlgTo709 on one frame
        if (BuildConfig.DEBUG) {
            ClipRecorder.forceHlgDerivedForTest = intent.getBooleanExtra("force_hlg_derived", false)
            if (intent.getBooleanExtra("hlg_convert_check", false)) ui.postDelayed({ stills.hlgConvertCheckForTest() }, 6000)
        }
        // any launch (debug): the level's drawing logged every N ms (1.2.0, #480)
        if (BuildConfig.DEBUG) overlay.levelLogEvery = intent.getLongExtra("level_log", 0L)
        if (BuildConfig.DEBUG) intent.getStringExtra("level_style")?.let { Prefs.put(Prefs.LEVEL_STYLE, Level.Style.of(it).key); Prefs.put(Prefs.LEVEL_ON, true) }
        // any launch (debug): Flip on or off (1.1.7, #461: the exposure tap with Flip); record tests
        // also take it below
        if (BuildConfig.DEBUG && intent.hasExtra("flip")) Prefs.put(Prefs.FLIP, intent.getBooleanExtra("flip", false))
        // any launch (debug): pictures decoded at more than 8 bits for the viewer (1.1.5, #446): the
        // files pushed into the app's testpics folder published, and a 10-bit AVIF that wide written
        if (BuildConfig.DEBUG && intent.getBooleanExtra("test_pictures", false)) {
            val px = intent.getIntExtra("test_avif10_px", 0)
            Thread({ TestPictures.make(applicationContext, px) }, "rm-testpics").start()
        }
        // any launch (debug): the battery label on or off (Settings > Monitoring), for the #434 shots
        if (BuildConfig.DEBUG && intent.hasExtra("show_battery")) Prefs.put(Prefs.SHOW_BATTERY, intent.getBooleanExtra("show_battery", false))
        // any launch (debug): a message shown again every 2 s for 12 s from 3 s on, for screenshots
        // of a long toast with the labels turned (1.1.4, #434)
        if (BuildConfig.DEBUG) intent.getStringExtra("test_toast")?.let { t ->
            for (k in 0 until 6) ui.postDelayed({ showToast(t) }, 3000L + 2000L * k)
        }
        // any launch: the first-run screen again (the tablet sheets, #414)
        if (intent.getBooleanExtra("show_onboarding", false)) Prefs.put(Prefs.ONBOARDED, false)
        // any launch: a tab opened (camera | media | settings), for screenshots (#414)
        intent.getStringExtra("open_tab")?.let { t ->
            val i = when (t) { "media" -> TAB_MEDIA; "settings" -> TAB_SETTINGS; else -> TAB_CAMERA }
            ui.postDelayed({ showTab(i) }, 2500)
        }
        // any launch: the clip's shape for the layout sheets (#387): auto | landscape | vertical
        intent.getStringExtra("layout_clip_shape")?.let { Prefs.put(Prefs.CLIP_SHAPE, ClipShape.Mode.of(it).key) }
        // any launch (1.3.1, #494): the video frame (16:9, 2.39, 1.85, 4:3, 1:1, custom), its custom ratio, the custom photo shape
        for (k in listOf(Prefs.VIDEO_FRAME, Prefs.VIDEO_FRAME_CUSTOM, Prefs.PHOTO_CUSTOM_RATIO)) intent.getStringExtra(k)?.let { Prefs.put(k, it) }
        // debug (1.4.6, #586): left-handed on or off, for the turned popover tour
        if (BuildConfig.DEBUG && intent.hasExtra("left_handed")) Prefs.put(Prefs.LEFT_HANDED, intent.getBooleanExtra("left_handed", false))
        // the photo shape for any test, not only a photo test (1.4.3, #558: phone-test's baseline resets it)
        intent.getStringExtra("photo_aspect")?.let { Prefs.put(Prefs.PHOTO_ASPECT, PhotoRules.Aspect.of(it).key) }
        // any launch (1.3.2, #505): what the volume keys do (off, system, shutter, zoom, exposure, iso, focus)
        intent.getStringExtra("volume_action")?.let { Prefs.put(Prefs.VOLUME_ACTION, ControlRules.Volume.of(it).key) }
        // any test: the long exposure's read-back fails (#344)
        photo.stackFailForTest = intent.getBooleanExtra("stack_fail", false)
        photo.stackAeLockForTest = intent.getBooleanExtra("stack_ae_lock_test", false)   // #473
        // any test: the lens counts as giving no RAW (#330)
        photo.noRawForTest = intent.getBooleanExtra("no_raw", false)
        // any test: every still format but JPEG fails to encode (#356)
        PhotoSaver.failEncodeForTest = intent.getBooleanExtra("fail_encoder", false)
        // any test: encoder surfaces tagged with this data space instead of BT.709 (0.5.2: shows the
        // encoder follows the tag; e.g. 281149440 = BT.601 625)
        SurfaceTags.forTest = intent.getIntExtra("surface_dataspace", 0)
        // the rotate button's choice for the run (-1: follow the phone)
        if (intent.hasExtra("rotate_to")) Prefs.put(Prefs.ROTATE_TO, intent.getIntExtra("rotate_to", -1))
        // 1.4.0 (debug): the recording direction lock (rec_lock -1, 0, 1, 3), a theme, the level's look, the preview layout,
        // and rounded corners to lay out for (test_corner_px), for the layout screenshots
        if (BuildConfig.DEBUG) {
            if (intent.hasExtra("rec_lock")) Prefs.put(Prefs.REC_LOCK, intent.getIntExtra("rec_lock", -1))
            if (intent.hasExtra("show_battery")) Prefs.put(Prefs.SHOW_BATTERY, intent.getBooleanExtra("show_battery", true))
            for (k in listOf(Prefs.THEME, Prefs.LEVEL_COLOUR, Prefs.LEVEL_WEIGHT, Prefs.PREVIEW_LAYOUT, Prefs.LEVEL_STYLE)) intent.getStringExtra(k)?.let { Prefs.put(k, it) }
            if (intent.hasExtra("level_on")) Prefs.put(Prefs.LEVEL_ON, intent.getBooleanExtra("level_on", true))
            testCornerPx = intent.getIntExtra("test_corner_px", 0)
            // 1.4.2 (#546): a popover opened once the camera is up, for the turn and layout-switch checks
            if (intent.hasExtra("open_cell")) intent.getIntExtra("open_cell", -1).let { c -> ui.postDelayed({ if (c >= 0) panel.toggleCell(c) }, 4500) }
            if (intent.hasExtra("open_tool")) intent.getIntExtra("open_tool", -1).let { t -> ui.postDelayed({ if (t >= 0) panel.toggleTool(t) }, 4500) }
        }
        // any test: exposure, white balance and focus automatic and no lock (phone-test's
        // baseline before every take, 0.5.1: a long press's lock kept run 2's takes dark)
        if (intent.getBooleanExtra("exposure_auto", false)) {
            Prefs.edit().putBoolean(Prefs.ISO_AUTO, true).putBoolean(Prefs.SHUTTER_AUTO, true).putBoolean(Prefs.WB_AUTO, true)
                    .putBoolean(Prefs.FOCUS_AUTO, true).putInt(Prefs.EV, 0).putBoolean(Prefs.AE_LOCK, false)
                    .putBoolean(Prefs.AEAF_LOCKED, false).putBoolean(Prefs.ISO_LOCK, false).putBoolean(Prefs.SHUTTER_LOCK, false)
                    .putBoolean(Prefs.WB_LOCK, false).putString(Prefs.CAM_SLOT, "").apply()
            Log.i(TAG, "test: exposure, white balance and focus automatic, no lock")
        }
        // any test: the mode to start in (photo | video), and the Photo mode's settings (#273)
        intent.getStringExtra("capture_mode")?.let { ModeSettings.switchTo(ModeSettings.Mode.of(it)) }
        // the self-test records: always in the Video mode, whatever mode the app was left in
        // (0.5.2: a self-test launched right after a Photo-mode test ran in Photo and couldn't record)
            ?: run { if (selfTestPath != null && ModeSettings.switchTo(ModeSettings.Mode.VIDEO)) Log.i(TAG, "self-test: switched to the Video mode") }
        if (photoTestPath != null) with(intent) {
            ModeSettings.switchTo(ModeSettings.Mode.PHOTO)
            getStringExtra("photo_format")?.let { Prefs.put(Prefs.PHOTO_FORMAT, PhotoRules.Format.of(it).key) }
            getStringExtra("photo_drive")?.let { Prefs.put(Prefs.PHOTO_DRIVE, PhotoRules.Drive.of(it).key) }
            getStringExtra("photo_aspect")?.let { Prefs.put(Prefs.PHOTO_ASPECT, PhotoRules.Aspect.of(it).key) }
            getStringExtra("long_kind")?.let { Prefs.put(Prefs.LONG_KIND, PhotoRules.LongKind.of(it).key) }
            for (k in listOf(Prefs.PHOTO_TIMER, Prefs.BURST_N, Prefs.BRACKET_N, Prefs.HDR_N, Prefs.INTERVAL_S, Prefs.INTERVAL_N, Prefs.LONG_S))
                if (hasExtra(k)) Prefs.put(k, getIntExtra(k, Prefs.intDefault(k)))
            if (hasExtra("hdr_keep")) Prefs.put(Prefs.HDR_KEEP, getBooleanExtra("hdr_keep", false))
            photo.testPresses = getIntExtra("presses", 1).coerceIn(1, 50)   // (1.3.1, #495)
            photo.testHoldBurstMs = getLongExtra("hold_burst_ms", 0L)   // the shutter held this long (1.3.1, #496)
            for (k in listOf(Prefs.SHUTTER_HOLD, Prefs.HOLD_FORMAT)) getStringExtra(k)?.let { Prefs.put(k, it) }
            for (k in listOf(Prefs.HOLD_RATE, Prefs.HOLD_MAX)) if (hasExtra(k)) Prefs.put(k, getIntExtra(k, Prefs.intDefault(k)))
            testHoldMs = getLongExtra("hold_ms", 3000)
        }
        testLens = intent.getIntExtra("lens", -1)
        // debug (1.3.0, #498): zoomed to the nearest step of this ratio once the camera (and the lens asked for,
        // --ei lens N) is set up, before a photo or record test runs
        if (BuildConfig.DEBUG && intent.hasExtra("zoom_to")) {
            testZoomWant = intent.getFloatExtra("zoom_to", 1f)
            testZoomLens = testLens
            testZoomShowMs = intent.getLongExtra("zoom_show_ms", 900L).coerceIn(300L, 60_000L)
            if (testLens >= 0) ui.postDelayed({ lenses.all().getOrNull(testZoomLens)?.let { if (it !== currentLens) selectLens(it) } }, 3000)
        }
        // the main back lens, whatever its index on this phone (#240): resolved once the lenses are read
        testMainLens = intent.getBooleanExtra("main_lens", false)
        // the resolution by its short side (2160 = 4K, 1080, 720), resolved once the camera is open (A3)
        testResolution = intent.getStringExtra("resolution")?.toIntOrNull() ?: 0
        // any test: the tiled 2D LUT texture even where 3D textures work (checks the other path)
        FramePipeline.tiledLutForTest = intent.getBooleanExtra("lut_tiled", false)
        // any test: every LUT load takes this much longer (an early press must be refused, #160)
        ColourController.loadDelayForTestMs = intent.getLongExtra("lut_delay_ms", 0)
        // any test: HLG10 asked for on any lens (which session path carries it, #185)
        forceHlgProfileForTest = intent.getBooleanExtra("force_hlg_profile", false)
        // any test: a camera error with a key dropped in the same message (#201)
        errorThenDropForTest = intent.getBooleanExtra("error_drop", false)
        // any test: errors after every set-up (#208); reopens that can't open the camera (#209)
        errorLoopForTest = intent.getBooleanExtra("error_loop", false)
        failReopenForTest = intent.getBooleanExtra("fail_reopen", false)
        // any test: the encoder list is built this much later (the codec decision waits, #226, #227)
        encoderDelayForTestMs = intent.getLongExtra("encoder_delay_ms", 0)
        // any test: the next still's copy-out has the pipeline released between two slices (#229)
        FramePipeline.releaseMidCopyForTest = intent.getBooleanExtra("release_mid_copy", false)
        // any launch: the Media tab's accessibility node clicked 2 s after camera-ready (#242)
        a11yClickMediaForTest = intent.getBooleanExtra("a11y_click_media", false)
        // any launch: the ISO readout's node clicked and its ruler scrolled one tick (#242)
        a11yRulerStepForTest = intent.getBooleanExtra("a11y_ruler_step", false)
        // any launch: the slate opened and its 'Take, increase' node clicked (#250)
        a11ySlateTakeForTest = intent.getBooleanExtra("a11y_slate_take", false)
        // any record test: afterwards, in the same process, the Photo mode and one JPEG (#331)
        thenPhotoForTest = intent.getBooleanExtra("then_photo", false)
        // any test: the first prepare reopens the camera, as an HLG10 decision does (#243)
        reopenOnceForTest = intent.getBooleanExtra("reopen_once", false)
        // any test: two test faces drawn as detected ones, with Show detected faces on (#225)
        OverlayDrawer.testFacesForTest = intent.getBooleanExtra("test_faces", false)
        if (recordTestPath != null) with(intent) {
            ClipRecorder.testMaxBytes = getLongExtra("max_bytes", 0)
            ClipRecorder.webmFailConfigureForTest = getBooleanExtra("vp9_fail_configure", false)   // #392
            ClipRecorder.webmFailWriteAtForTest = getIntExtra("webm_fail_write", 0)   // #400
            ClipRecorder.webmFailStopForTest = getBooleanExtra("webm_fail_stop", false)   // #428
            ClipRecorder.testFreeBytes = getLongExtra("free_bytes", -1)
            ClipRecorder.testFailStart = getBooleanExtra("fail_start", false)
            ClipRecorder.testFailProxyStart = getBooleanExtra("fail_proxy_start", false)
            ClipRecorder.testProxyMaxBytes = getLongExtra("proxy_max_bytes", 0)
            ClipRecorder.testFailNextPart = getBooleanExtra("fail_next_part", false)
            ClipRecorder.testProxyDelayMs = getLongExtra("proxy_delay_ms", 0)   // #244
            ClipRecorder.testProxyPartFail = getBooleanExtra("proxy_part_fail", false)   // #451
            FramePipeline.failForTest = getBooleanExtra("fail_gl", false)
            FramePipeline.badShaderForTest = getBooleanExtra("bad_shader", false)
            FramePipeline.delayForTestMs = getLongExtra("gl_delay_ms", 0)
            CameraController2.test_no_extra = getBooleanExtra("no_surface", false)
            // the phone taken to be held this way (90: sideways), lying on a table (0.5.1)
            testOrientation = getIntExtra("test_orientation", -1)
            // every take straight from the camera, whatever the codec (#261's path on the emulator)
            directForTest = getBooleanExtra("direct", false)
            // the phone turned to this side just before the press (#334)
            testTurnBeforePress = getIntExtra("turn_before_press", -1)
            // track mode for the take (#297)
            if (hasExtra("track")) Prefs.put(Prefs.TRACK, getBooleanExtra("track", false))
            // 23.976 / 29.97 ... for the take (#299)
            if (hasExtra("fractional")) Prefs.put(Prefs.FRACTIONAL, getBooleanExtra("fractional", false))
            // the next direct prepare fails (#370); each build waits after the discard (#368)
            ClipRecorder.directFailOnceForTest = getBooleanExtra("direct_fail_once", false)
            ClipRecorder.buildDelayForTestMs = getLongExtra("build_delay_ms", 0)
            testPressAgain = getBooleanExtra("press_again", false)
            // a timelapse: seconds between frames (timelapse video)
            getStringExtra("lapse_s")?.let { Prefs.put(Prefs.LAPSE_S, it) }
            // record test only: optional settings for the test run (they stay saved)
            // the old extra: true = always vertical; false = the default (follow the phone)
            if (hasExtra("vertical")) Prefs.put(Prefs.CLIP_SHAPE, if (getBooleanExtra("vertical", false)) "vertical" else "auto")
            getStringExtra("clip_shape")?.let { Prefs.put(Prefs.CLIP_SHAPE, ClipShape.Mode.of(it).key) }
            if (hasExtra("proxy")) Prefs.put(Prefs.PROXY, getBooleanExtra("proxy", false))
            if (hasExtra("look_in_proxy")) Prefs.put(Prefs.LOOK_IN_PROXY, getBooleanExtra("look_in_proxy", true))   // #212
            if (hasExtra("flip")) Prefs.put(Prefs.FLIP, getBooleanExtra("flip", false))
            if (hasExtra("mirror")) Prefs.put(Prefs.MIRROR_FRONT, getBooleanExtra("mirror", true))
            if (hasExtra("fps")) Prefs.put(Prefs.FPS, getIntExtra("fps", 24))
            // e.g. "none" to measure record start on the picture alone (#109)
            getStringExtra("audio_src")?.let { Prefs.put(Prefs.AUDIO_SRC, it) }
            // colour pipeline and formats for the run (docs/COLOUR.md, BUILDING.md)
            getStringExtra("colour_mode")?.let { Prefs.put(Prefs.COLOUR_MODE, it) }
            getStringExtra("lut")?.let { Prefs.put(Prefs.LUT, it) }
            getStringExtra("lut_interp")?.let { Prefs.put(Prefs.LUT_INTERP, it) }
            getStringExtra("codec")?.let { Prefs.put(Prefs.CODEC, it) }
            // a colour profile for the take (#301): standard | flat | loglow | log | logstrong; after
            // colour_mode and lut, so it applies over the script's everyday settings
            getStringExtra("colour_profile")?.let { key ->
                val e = Prefs.edit()
                for ((k, v) in ColourProfile.settings(ColourProfile.P.of(key),
                        Prefs.str(Prefs.COLOUR_MODE), Prefs.str(Prefs.LUT))) e.putString(k, v)
                e.apply()
            }
            getStringExtra("still_format")?.let { Prefs.put(Prefs.STILL_FORMAT, it) }
            // stills during the take: "still" (one) or "stills" N, spread over it (#154, #178)
            testStills = getIntExtra("stills", if (getBooleanExtra("still", false)) 1 else 0)
            Stills.oomForTest = getBooleanExtra("still_oom", false)   // #176
            FramePipeline.pboOomOnceForTest = getBooleanExtra("pbo_oom", false)   // #190
            FramePipeline.hlgRefusedForTest = getBooleanExtra("hlg_refused", false)   // #187
            if (getBooleanExtra("hlg_prepare_fail", false)) {   // #206: HLG chosen, its first prepare fails otherwise
                ClipRecorder.forceHlgForTest = true
                ClipRecorder.hlgPrepareFailOnceForTest = true
            }
            testHoldMs = getLongExtra("hold_ms", 2500)
            testPauseMs = getLongExtra("pause_ms", 0)   // 0.5.1
            testPauses = getIntExtra("pauses", 1).coerceIn(1, 4)   // 1.1.4 (#440): more than one pause in a take
            testLutDeleteMidTake = getBooleanExtra("lut_delete_mid_take", false)   // 1.1.8 (#470)
            testDoublePress = getBooleanExtra("double_press", false)
            testProxyOnAtPress = getBooleanExtra("proxy_on_at_press", false)   // #230
            testProxyRace = getBooleanExtra("proxy_race", false)   // #236
        }
    }

    // ------------------------------------------------------------------------------------------
    // building the screen

    private fun buildViews() {
        root = Root(this)
        root.setBackgroundColor(Theme.BG)
        previewHost = PreviewHost(this)
        previewHost.setBackgroundColor(0xFF000000.toInt())
        root.addView(previewHost)
        infoBack = Hud.Backing(this)
        infoBack2 = Hud.Backing(this)
        ctrlBack = Hud.Backing(this)
        root.addView(infoBack)
        root.addView(infoBack2)
        root.addView(ctrlBack)
        tabBack = Hud.Backing(this).apply { set(Theme.DEEP, 0f) }   // the sideways tab strip's own backing (1.4.4, #566)
        root.addView(tabBack)

        timecode = Hud.Timecode(this)
        root.addView(timecode)
        battery = label(12f).apply { gravity = android.view.Gravity.CENTER }   // turns in place (#434)
        // the clock and battery (1.4.0, #527): the phone's bars are hidden on the camera screen, so Reelmark shows them,
        // a slim pill that turns with the controls
        battery.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Theme.EDGE_SCRIM)
            cornerRadius = Theme.dp(11f)
        }
        battery.setPadding(Theme.dpi(6f), Theme.dpi(2f), Theme.dpi(6f), Theme.dpi(2f))   // slimmer: it fits the tab strip (1.4.3, #552)
        // the clock over the battery when there is no room for one line (1.4.1, #538: one line in a fixed box lost the
        // battery); the clock itself never breaks (LayoutRules.statusLine)
        battery.isSingleLine = false
        battery.maxLines = 2
        battery.ellipsize = android.text.TextUtils.TruncateAt.END
        root.addView(battery)
        zoomPill = Hud.ZoomPill(this)   // the zoom while it changes (1.4.4, #563)
        root.addView(zoomPill)
        resBadge = label(11f).apply { gravity = android.view.Gravity.CENTER }
        // in dp (1.4.4, with #569: at font scale 2.0 the badge grew over the frame rate and EV readouts in the column)
        resBadge.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP, 11f)
        resBadge.setBackgroundColor(0xCC000000.toInt())
        resBadge.setPadding(Theme.dpi(5f), Theme.dpi(1f), Theme.dpi(5f), Theme.dpi(1f))
        root.addView(resBadge)

        histogram = Hud.Histogram(this)
        meters = Hud.Meters(this)
        storage = Hud.Storage(this)
        record = Hud.RecordButton(this)
        record.setOnClickListener { pressMain() }
        // holding the shutter in Photo (1.3.1, #496): a burst, a focus and exposure lock, or nothing more
        record.holdAfterMs = PhotoRules.HOLD_AFTER_MS
        record.onHold = { held -> if (photo.on && tab == TAB_CAMERA) { if (held) photo.holdStart() else photo.holdStop() } }
        root.addView(histogram)
        root.addView(meters)
        root.addView(storage)

        readouts = Hud.ReadoutStrip(this)
        readoutsRight = Hud.ReadoutStrip(this)
        readouts.setOnItem { _, i -> if (photo.on && i == C_FPS) panel.toggleTool(T_EV) else panel.toggleCell(i) }
        readoutsRight.setOnItem { _, i -> panel.toggleCell(C_ISO + i) }
        root.addView(readouts)
        root.addView(readoutsRight)

        tools = Hud.IconBar(this)
        tools.setOnItem { _, i ->
            val t = toolOrder().getOrElse(i) { -1 }
            if (t >= 0)
                onToolTapped(t)
        }
        root.addView(tools)
        root.addView(record)

        // 0.5.1: turn Reelmark without the system's auto-rotate; hide or show the controls; pause
        rotateBtn = Hud.RoundButton(this, Icons.ROTATE, "Turn the screen")
        rotateBtn.setOnClickListener { rotateNext() }
        hideBtn = Hud.RoundButton(this, Icons.EYE_OFF, "Hide the controls")
        hideBtn.setOnClickListener { toggleCleanUi() }
        pauseBtn = Hud.RoundButton(this, Icons.PAUSE, "Pause the take")
        pauseBtn.setOnClickListener { if (recorder.isPaused) recorder.resume() else recorder.pause() }
        pauseBtn.visibility = View.GONE

        panel = ControlPanel(this)
        root.addView(panel.view())
        // the round buttons above the panel, in drawing and for touch (0.5.3, #339: sideways an
        // open panel was drawn over the pause button, and a tap there moved a chip mid-take)
        root.addView(rotateBtn)
        root.addView(hideBtn)

        tabs = Hud.TabBar(this)
        // Photo | Video | Media | Settings: the first two are the camera in each mode (#273)
        tabs.setOnItem { _, i ->
            val t = barTab(i)
            barMode(i)?.let { m ->
                if (tab != TAB_CAMERA) showTab(TAB_CAMERA)
                setMode(m)
                tabs.setCurrent(tabBar(tab, photo.on))
                return@setOnItem
            }
            showTab(t)
        }
        root.addView(tabs)
        tabInset = View(this).apply { setBackgroundColor(Theme.DEEP) }
        root.addView(tabInset)
        // sideways the pause button sits in the tab strip beside the record button (#479): above it
        root.addView(pauseBtn)
        tabs.setCurrent(tabBar(TAB_CAMERA, photo.on))

        toast = label(14f)
        // an opaque backing a shade lighter than the panels, with an edge, so it shows wherever it lies, the readouts
        // included (1.4.2, #548: at 88 % of the panels' own colour it was lost over them)
        toast.background = android.graphics.drawable.GradientDrawable().apply {
            setColor(Theme.PANEL_HI)
            cornerRadius = Theme.dp(10f)
            setStroke(maxOf(1, (Theme.dp(1f) * Theme.strokeScale).roundToInt()), Theme.TEXT_OFF)
        }
        toast.setPadding(Theme.dpi(14f), Theme.dpi(8f), Theme.dpi(14f), Theme.dpi(8f))
        toast.visibility = View.GONE
        root.addView(toast)

        applyOrientation()
    }

    private fun label(sp: Float) = TextView(this).apply {
        setTextColor(Theme.TEXT)
        textSize = sp
        typeface = Theme.BOLD
    }

    private fun applyOrientation() {
        val l = layLand
        // the readouts and tools sit outside the picture on their own backing, sideways (1.2.0, #479)
        // and upright too (1.2.2, #492: their words vanished on a bright wall); in fill the backing is
        // translucent
        // the controls turned lie over the picture's edges (1.4.0, #537): their words get a shadow
        val over = turnedNow()
        shapeShown = frameVertical()
        readouts.setOverlay(over)
        readoutsRight.setOverlay(false)
        readoutsRight.visibility = View.GONE
        histogram.setCard(!over)
        meters.setCard(!over)
        storage.setCard(!over)
        storage.setChip(l || frameVertical())   // a chip in the upright top bar too (#492)
        tabs.setCompact(l)
        tools.setVertical(l)
        tools.setOverlay(over)
        val order = toolOrder()
        tools.setIcons(order.map { TOOL_ICONS.getOrElse(it) { 0 } }.toIntArray(), order.map { TOOL_NAMES.getOrElse(it) { "" } }.toTypedArray())
        timecode.setTextScale(if (l) 0.82f else 1f)
        tabs.setVertical(l)
        resBadge.visibility = if (l) View.VISIBLE else View.GONE
        applyPanelForm()   // the popover's form before the layout (1.4.1, #543)
        refreshTools()
        refreshReadouts()
    }

    internal fun applySystemBars() {
        val c = window.insetsController ?: return
        c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        // 1.4.0 (#527): the camera screen hides the phone's bars (a swipe from an edge shows them for a moment) and shows
        // the clock and battery itself; 1.3.x kept them, and the status bar ran over the readouts' labels sideways and
        // left an empty band upright. Media and Settings keep them, the navigation bar unless Settings hides it (0.5.1:
        // hidden, the first swipe from the edge only brings it back, so the back gesture took two swipes there)
        if (tab == TAB_CAMERA) c.hide(WindowInsets.Type.systemBars())
        else {
            c.show(WindowInsets.Type.statusBars())
            if (Prefs.bool(Prefs.HIDE_NAV)) c.hide(WindowInsets.Type.navigationBars()) else c.show(WindowInsets.Type.navigationBars())
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        applyPanelForm()   // a resized window may change the sideways layout under an open popover (1.4.2, #546)
        val l = newConfig.orientation == Configuration.ORIENTATION_LANDSCAPE
        if (l != landscape) {
            landscape = l
            applyOrientation()
            applySystemBars()
            media?.setLandscape(l)
            settings?.setLandscape(l)
            slate?.setLandscape(l)
            root.requestLayout()
        }
        // the screen turned: keep the camera picture upright (the engine isn't recreated)
        ui.post {
            keepPictureUpright()
            refreshRecLockMark()   // the lock's mark points the clip's up on the turned screen (1.4.0, #536)
        }
    }

    private fun keepPictureUpright() {
        if (preview.cameraController != null)
            preview.setCameraDisplayOrientation()
        colour.updateMapping()   // the LUT preview turns with the display too
    }

    // ------------------------------------------------------------------------------------------
    // lifecycle

    /** A 180-degree turn (one landscape side to the other) changes no configuration, so the
     *  display itself is watched to keep the picture upright. */
    private var lastRotation = -1

    /** How the phone is physically held (clockwise degrees: 0, 90, 180, 270), from the motion
     *  sensor, so clips come out upright even with the system rotation lock on (#38). -1 until known. */
    @Volatile
    internal var deviceOrientation = -1
    private lateinit var orientation: OrientationEventListener

    // ---- the level meter during a take (1.1.3, #417) ----

    /** The run of the take's meter now (a new one ends the last). */
    @Volatile private var takeMeterRun = 0
    @Volatile private var takeDb = -90f
    private val takeMeterPending = java.util.concurrent.atomic.AtomicBoolean()
    /** Shows the newest level: one update waits at a time, so a busy screen never builds a queue. */
    private val showTakeLevel = Runnable {
        takeMeterPending.set(false)
        if (MeterChain.takeLevelShows(isRecording, takeMeterOn, tapShowing)) {   // takeMeterOn: never after the stop (#564)
            meters.set(takeDb, takeDb)
            chainFrame(takeCapNs, takeReadNs)
        }
    }

    // ---- the take meter's chain and source (1.3.0, #499) ----

    /** The reading shown's capture and read times (ns, -1 unknown). */
    @Volatile private var takeCapNs = -1L
    @Volatile private var takeReadNs = -1L
    /** The take's chain from the sound to the screen, logged every 5 s (debug builds). */
    private var takeChain: MeterChain? = null
    /** An MP4 take: the meter's own reader runs alongside the recorder, when it last heard sound, and whether
     *  it is what the meter shows (else MediaRecorder's peak). */
    @Volatile private var tapStarted = false
    @Volatile private var tapHeardMs = -1L
    @Volatile private var tapShowing = false
    @Volatile private var takeStartMs = 0L

    /** The meter's own reader: the idle meter, and during an MP4 take where the phone lets it hear the
     *  microphone alongside the recorder (1.3.0, #499: MediaRecorder's peak came about half a second late). */
    private fun onMeterLevels(l: Float, r: Float) {
        if (takeMeterOn && (l > -89.9f || r > -89.9f)) tapHeardMs = SystemClock.uptimeMillis()
        // the reader's levels, but while a take's meter is on and the reader is silenced (1.4.3, #551: from the stop
        // press on they show at once, not a second later when the clip is finished)
        if (!MeterChain.readerShows(takeMeterOn, tapShowing)) return   // the recorder's own level is shown instead
        meters.set(l, r)
        if (takeMeterOn) chainFrame(audio.newestCaptureNs(), -1L)
    }

    /** Debug (1.4.4, #565): the take records with no meter reader beside it. */
    @Volatile private var testTakeReaderOff = false

    /** Debug (1.4.4, #565): reads the meter's source and the recording's side by side for 3 s and keeps their offset, so the
     *  meter shows the recording's level. The meter is stopped meanwhile and started again after. */
    private fun meterSourceCheck() {
        if (isRecording || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        val rec = audioSource()
        val external = Microphones.chosen(this)?.let { it.type != android.media.AudioDeviceInfo.TYPE_BUILTIN_MIC } ?: false
        Thread({
            // the meter's own reader closed first (1.4.9, #599), then the two read side by side, the meter's picked as it picks it
            if (!audio.stopAndJoin(2000)) Log.w(TAG, "meter source check (#565): the meter's reader didn't close in 2 s")
            val r = AudioMeter.compareSources(rec, 3000, external)
            ui.post {
                if (r == null) Log.i(TAG, "meter source check (#565): the two sources couldn't be read together; result=none")
                else if (r[0].toInt() == rec) Log.i(TAG, "meter source check (#565): the meter reads the recording's own source $rec; result=kept")
                else {
                    val m = r[0].toInt()
                    val off = MeterChain.sourceOffset(r[1], r[2])
                    if (off != null) Prefs.put(MeterChain.offsetKey(m, rec), off)
                    Log.i(TAG, String.format(java.util.Locale.US, "meter source check (#565): source %d at %.1f dB, the recording's source %d at %.1f dB: %s",
                            m, r[1], rec, r[2], if (off != null) String.format(java.util.Locale.US, "offset %+.1f dB; result=kept", off) else "too little sound to compare; result=none"))
                }
                startAudio()
            }
        }, "rm-sourcecheck").apply { isDaemon = true }.start()
    }

    /** A take's meter is on (from the take's start to the stop press, 1.4.3, #551). */
    @Volatile private var takeMeterOn = false

    /** The stop is pressed (1.4.3, #551): the take's meter ends at once, so the meter falls straight to the live level
     *  (the reader, which goes on as the idle meter) or to silence where there is no reader. */
    private fun takeMeterToIdle() {
        if (!takeMeterOn) return
        takeMeterOn = false
        takeMeterRun++
        if (!tapStarted || !tapShowing) meters.set(-90f, -90f)
    }

    /** The meter was set to a reading captured at [capNs] and read at [readNs]: its time on screen is noted
     *  at the next frame. */
    private fun chainFrame(capNs: Long, readNs: Long) {
        val chain = takeChain ?: return
        if (!BuildConfig.DEBUG) return
        val shown = System.nanoTime()
        meters.postOnAnimation {
            chain.note(capNs, readNs, shown, System.nanoTime())?.let { Log.i(TAG, it) }
        }
    }

    /** During a take the microphone is the recorder's: its level is read every 40 ms on a thread of
     *  its own (not the screen's, which slips under load), time-stamped, and put through the same
     *  ballistics as the idle meter (VU or Peak as chosen). */
    private fun startTakeMeter() {
        val run = ++takeMeterRun
        takeDb = -90f   // a new take starts from silence, not the last take's level (1.2.2, #477)
        val vuChosen = Prefs.str(Prefs.METER).startsWith("vu")
        // VU needs the sound's rms: a WebM take gives it; MediaRecorder gives only its peak, so an
        // MP4 take's meter shows Peak (a peak taken as a sine's rms read 9-15 dB hot for speech, #431)
        // decided from the take's kind, not by reading (and so draining) its levels (#463)
        val webm = recorder.takeIsWebm()
        val bal = AudioMeter.Ballistics(AudioMeter.takeVu(vuChosen, webm))
        takeChain = MeterChain(if (webm) "VP9 take" else "MP4 take")
        takeMeterOn = true
        takeCapNs = -1L
        takeReadNs = -1L
        tapHeardMs = -1L
        takeStartMs = SystemClock.uptimeMillis()
        // the meter's own reader alongside the recorder, where the phone lets it hear (#499), a VP9 take too (1.4.3,
        // #551: the VP9 recorder's own reader came ~165 ms after capture; the meter's has a low-latency source)
        tapStarted = Prefs.bool(Prefs.SHOW_METERS) && Prefs.str(Prefs.AUDIO_SRC) != "none" && !testTakeReaderOff &&
                checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (testTakeReaderOff) Log.i(TAG, "meter during the take: the meter's own reader is off for this test (#565)")
        tapShowing = tapStarted
        if (tapStarted) audio.start(if (Prefs.str(Prefs.CHANNELS) == "mono") 1 else 2, vuChosen, audioSource(), Microphones.chosen(this))
        else if (vuChosen && !webm) Log.i(TAG, "meter during the take: Peak (the recorder gives no average level, #431)")
        Thread({
            var said = false
            var last = SystemClock.elapsedRealtimeNanos()
            var since = last
            var polls = 0
            var sum = 0.0
            var longest = 0.0
            while (takeMeterRun == run) {
                try {
                    Thread.sleep(TAKE_METER_MS)
                } catch (_: InterruptedException) {
                    break
                }
                if (takeMeterRun != run) break
                val now = SystemClock.elapsedRealtimeNanos()
                val dt = (now - last) / 1e6   // the reading's real length
                last = now
                val lv = recorder.levels()
                if (tapStarted) {
                    // the meter's own reader still hears the microphone, or Android silences it (exact zeros)
                    val live = MeterChain.tapLive(SystemClock.uptimeMillis(), tapHeardMs, takeStartMs)
                    if (live != tapShowing || (!said && SystemClock.uptimeMillis() - takeStartMs > 1500)) {
                        tapShowing = live
                        said = true
                        Log.i(TAG, if (live) "meter during the ${if (webm) "VP9" else "MP4"} take: the microphone read alongside the recorder (#499, #551)"
                        else "meter during the ${if (webm) "VP9" else "MP4"} take: the phone silences a second reader during a take, so the recorder's own " +
                                "level is shown (#499)")
                    }
                }
                // a WebM poll with no new sound is skipped, not shown as silence (#472)
                if (!tapShowing) AudioMeter.takeReading(bal, lv, dt)?.let { db ->
                    takeDb = db
                    takeCapNs = if (lv.size > 4) lv[4].toLong() else -1L
                    takeReadNs = if (lv.size > 5) lv[5].toLong() else System.nanoTime()   // MediaRecorder: read now
                    if (takeMeterPending.compareAndSet(false, true)) ui.post(showTakeLevel)
                }
                polls++
                sum += dt
                if (dt > longest) longest = dt
                if (BuildConfig.DEBUG && now - since > 5_000_000_000L) {
                    Log.i(TAG, String.format(java.util.Locale.US, "meter during the take: a poll every %.1f ms on average, the longest %.1f ms (%d polls, %s, #417)",
                            sum / polls, longest, polls, if (bal.vu) "VU" else "Peak"))
                    since = now
                    polls = 0
                    sum = 0.0
                    longest = 0.0
                }
            }
        }, "rm-meter").apply { isDaemon = true }.start()
    }

    private fun stopTakeMeter() {
        takeMeterToIdle()
        takeChain?.let { c -> if (BuildConfig.DEBUG) Log.i(TAG, c.summary() + " at the take's end") }
        takeChain = null
        // the meter's own reader goes on as the idle meter (1.4.3, #551: 1.4.2 stopped it and started another)
        tapStarted = false
        tapShowing = false
    }

    // ---- labels and icons turned in place with the phone (1.1.2, #413) ----

    private var glyphTarget = 0f

    /** The person's frame (1.2.2, #488, #490, #491): when the screen stays still (the system's
     *  auto-rotate off, the rotate button, the lock) and the phone is held another way, the camera
     *  screen is laid out for the way the person holds it and each control is turned onto the screen
     *  as a whole (View.rotation, which turns its touches too), as if the screen had turned with the
     *  phone; the picture stays as the camera sees it. It changes at once, at the motion sensor's turn
     *  point (OrientationMath), together with the clip's shape. 1.1.2 (#413) turned the labels in
     *  place over 260 ms and laid the screen out again when the animated turn passed 45 degrees (the
     *  snap the person saw), and kept the screen's own layout with its readouts cramped. */
    internal fun updateGlyphTurn() {
        val target = if (tab == TAB_CAMERA) GlyphTurn.target(deviceOrientation, 90 * (display?.rotation ?: 0), screenFollows()) else 0f
        if (target == glyphTarget) return
        glyphTarget = target
        GlyphTurn.deg = 0f   // the controls turn whole: nothing turns in place
        overlay.turnTarget = target
        applyOrientation()
        applySystemBars()
        root.requestLayout()
        invalidateAll(root)
        Log.i(TAG, "layout (#488): controls turned ${target.toInt()} degrees from the screen (phone at $deviceOrientation, screen at ${90 * (display?.rotation ?: 0)}), laid out ${if (layLand) "sideways" else "upright"}, clip ${if (clipVertical()) "vertical" else "landscape"}")
    }

    /** Whether the screen turns with the phone by itself: auto-rotate on and nothing locked (the
     *  rotate button, the orientation lock). Then the labels never turn (#433). */
    private fun screenFollows(): Boolean {
        if (Prefs.integer(Prefs.ROTATE_TO) in 0..3 || Prefs.bool(Prefs.LOCK_ORIENT)) return false
        return try {
            android.provider.Settings.System.getInt(contentResolver, android.provider.Settings.System.ACCELEROMETER_ROTATION, 1) == 1
        } catch (_: Exception) {
            true
        }
    }

    /** The camera screen is laid out sideways: as the person holds the phone (1.2.2), the screen's
     *  own shape or, with the controls turned a quarter from it, the other one. */
    private val layLand: Boolean get() = ControlRules.personLandscape(landscape, Math.round(glyphTarget))

    /** Whether the last sideways layout had the left column (else the strips), and whether a layout pass is running now
     *  (1.4.1, #543). */
    private var lastLandSide = true
    internal var layingOut = false

    /** The open popover's form, a column or a strip, set before the layout (1.4.1, #543: 1.4.0 set it inside the layout
     *  pass, which could ask for another layout from inside one). */
    internal fun applyPanelForm() {
        if (::panel.isInitialized) panel.setLandscape(LayoutRules.popoverColumn(layLand, if (layLand) comingLandSide() else lastLandSide,
                panel.openCell() >= 0))
    }

    /** Whether the coming sideways layout has the left column (else the strips), from the window's size now, the safe area
     *  and the controls' turn (1.4.2, #546): a window resized with a popover open changes it before the layout pass sees
     *  it, so the popover's form is set beforehand. */
    private fun comingLandSide(): Boolean {
        val b = windowManager.currentWindowMetrics.bounds
        if (b.width() <= 0 || b.height() <= 0) return lastLandSide
        val turn = Math.round(glyphTarget)
        val quarter = turn % 180 != 0
        val w = (if (quarter) b.height() else b.width()).toFloat()
        val h = (if (quarter) b.width() else b.height()).toFloat()
        val ins = ControlRules.personInsets(barInsets.left.toFloat(), barInsets.top.toFloat(), barInsets.right.toFloat(),
                barInsets.bottom.toFloat(), turn)
        val shape = if (frameVertical()) 1f / frameRatio() else frameRatio()
        return ControlRules.landscapeLayout(ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT)), ins[0], ins[1], w - ins[2],
                h - ins[3], shape, Theme.dp(1f)).side
    }

    /** The controls are turned from the screen now (1.4.0, #537): they lie over the picture's edges, on translucent backings. */
    private fun turnedNow(): Boolean = Math.round(glyphTarget) != 0

    /** The system's auto-rotate (or its kept rotation) changed while the screen is open (1.2.2, #489):
     *  the orientation asked for again, and the controls' turn with it. */
    private val rotationSetting = object : android.database.ContentObserver(ui) {
        override fun onChange(selfChange: Boolean) {
            SettingsScreen.applyOrientationLock(this@CineActivity)
            updateGlyphTurn()
        }
    }

    private fun invalidateAll(v: View) {
        v.invalidate()
        if (v is ViewGroup) for (i in 0 until v.childCount) invalidateAll(v.getChildAt(i))
    }

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit

        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            val r = display?.rotation ?: -1
            if (r != lastRotation) {
                lastRotation = r
                keepPictureUpright()
                updateGlyphTurn()
            }
        }
    }

    /** A rebuild of the screen (a new accent colour or overlay opacity, a density change) comes back
     *  to the tab that was open, Settings at the same place (0.5.1: an accent change left Settings). */
    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, tab)
        settings?.let {
            outState.putInt(STATE_SETTINGS_Y, it.scrollY)
            outState.putInt(STATE_SETTINGS_PANEL, it.panelShown.ordinal)
        }
    }

    override fun onResume() {
        val firstResume = !firstDraw.done
        if (firstResume) mark("onCreate end to onResume")
        super.onResume()
        resumed = true
        recovery.reset()   // back to the app: a camera that gave up is tried afresh (#209)
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, ui)
        for (k in arrayOf(android.provider.Settings.System.ACCELEROMETER_ROTATION, android.provider.Settings.System.USER_ROTATION))
            contentResolver.registerContentObserver(android.provider.Settings.System.getUriFor(k), false, rotationSetting)
        SettingsScreen.applyOrientationLock(this)   // auto-rotate may have changed while away (#489)
        if (orientation.canDetectOrientation())
            orientation.enable()
        publishPipelineSurface()   // this screen's surface, before the camera opens (#77)
        // live positions for the clips while the screen is open (#62); a moment after the screen
        // shows, so the location service's binder calls never delay the camera at start
        ui.postDelayed(startLocation, 1000)
        if (firstResume) mark("resume: surfaces, listeners")
        if (hasCameraPermission() && Prefs.bool(Prefs.ONBOARDED))
            preview.onResume()
        if (firstResume) mark("resume: camera open asked")
        onboarding?.refresh()   // back from the system settings page (#52)
        updateTone()
        startTicker()
        startAudio()
        ui.postDelayed(startLevelLater, 600)   // the level (B12): after the camera starts, never before it
        if (tab == TAB_MEDIA)
            media?.reload()
        media?.resumeViewer()   // the clip back where it was (#421)
        if (firstResume) mark("resume: tone, ticker, audio")
    }

    override fun onPause() {
        resumed = false
        overlay.pause()   // no analysis copies in the background (#384)
        media?.pauseViewer()   // a clip in the viewer lets its decoder go (#408, #421)
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
        contentResolver.unregisterContentObserver(rotationSetting)
        orientation.disable()
        ui.removeCallbacks(startLevelLater)
        stopLevel()
        deviceOrientation = -1   // the phone may be turned while away; read it afresh (#76)
        ui.removeCallbacks(startLocation)
        app.stopLocation()
        ui.removeCallbacks(ticker)
        audio.stop()
        // always: a start still queued on the recorder thread runs first, then this stops it,
        // so nothing keeps recording in the background (#32)
        recorder.stop()
        recorder.unprepare()   // the prepared clip holds the microphone and a file
        dropDirect("paused")   // its recorder is released: the reopen must not use its surface (#332)
        if (recState != RecState.IDLE)
            setRecState(RecState.STOPPING)
        preview.onPause()
        withdrawPipelineSurface()   // only if still this screen's (#34, #77)
        ClipNotes.flushSoon()   // don't keep notes waiting for the debounce when leaving (#89)
        tone?.release()
        tone = null
        super.onPause()
    }

    override fun onDestroy() {
        preview.onDestroy()
        dropDirect("closed")
        withdrawPipelineSurface()
        // The recorder finishes a running take (proxy included) first and only then lets the
        // GPU pipeline go, which it still needs while finishing (#75, #95).
        val p = pipeline
        recorder.release { p.release() }
        overlay.release()
        super.onDestroy()
    }

    /** The record cue's tone: made when the screen shows or the cue setting changes, never at the
     *  press (a binder call that can fail, #57); released when the cue is off (#86). */
    internal fun updateTone() {
        val want = resumed && Prefs.str(Prefs.INDICATOR).startsWith("beep")
        if (want && tone == null) {
            tone = try {
                ToneGenerator(AudioManager.STREAM_SYSTEM, 70)
            } catch (_: RuntimeException) {
                null
            }
        } else if (!want && resumed) {
            tone?.release()
            tone = null
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus)
            applySystemBars()
    }

    internal fun hasCameraPermission() = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    internal fun showOnboarding() {
        if (onboarding != null)
            return
        val o = OnboardingScreen(this) {
            Prefs.put(Prefs.ONBOARDED, true)
            onboarding?.let { root.removeView(it.view()) }
            onboarding = null
            if (resumed)
                preview.onResume()
            startAudio()
        }
        onboarding = o
        root.addView(o.view())
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        // precise location just granted (Settings > Save location, #132): listen now
        if (resumed && ::app.isInitialized &&
                checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED)
            app.startLocation()
        onboarding?.let {
            it.onResult(requestCode, permissions, grantResults)
            it.refresh()
        }
        if (requestCode == REQ_MEDIA_IMAGES) media?.reload()   // the photos now listed (#405)
    }

    /** Media asked once this run for the photos permission an updated install lacks (#405). */
    private var askedMediaImages = false

    @android.annotation.SuppressLint("InlinedApi")
    private fun askMediaImagesIfMissing() {
        if (askedMediaImages || Build.VERSION.SDK_INT < 33) return
        if (checkSelfPermission(Manifest.permission.READ_MEDIA_VIDEO) != PackageManager.PERMISSION_GRANTED) return   // onboarding's to ask
        if (checkSelfPermission(Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED) return
        askedMediaImages = true
        Log.i(TAG, "media: asking for the photos permission (an install from before 1.1.1, #405)")
        requestPermissions(OnboardingScreen.perms(2, Build.VERSION.SDK_INT).filter { it != Manifest.permission.READ_MEDIA_VIDEO }.toTypedArray(),
                REQ_MEDIA_IMAGES)
    }

    /** Settings > Manage LUTs > Import: the system file picker (any file: .cube has no MIME type). */
    internal fun importLut() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*")
        try {
            startActivityForResult(i, REQ_LUT)
        } catch (_: Exception) {
            showToast("No file picker found")
        }
    }

    /** The clip's size now (for which codecs can take it): width, height. */
    internal fun clipSize(): IntArray = if (cameraOpen()) recordSpec().let { intArrayOf(it.width, it.height) } else intArrayOf(1920, 1080)

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_LUT) {
            val uri = data?.data
            if (resultCode == Activity.RESULT_OK && uri != null) {
                // the screen may have been rebuilt while the picker was open: Settings first (#179)
                if (settings == null) {
                    Log.i(TAG, "LUT picked after the screen was rebuilt: opening Settings for it")
                    showTab(TAB_SETTINGS)
                }
                settings?.onLutPicked(uri)
            }
            return
        }
        // The screen may have been rebuilt (density change, process death) while the picker or
        // the delete confirmation was open: bring the Media tab back so the result isn't lost (#90).
        if (media == null && MediaScreen.handles(requestCode))
            showTab(TAB_MEDIA)
        media?.onActivityResult(requestCode, resultCode, data)
    }

    /** What the back gesture does now (B9): close the slate, then a Settings page, then leave
     *  Media or Settings for the camera, then close the open panel; only then leave the app. */
    enum class BackStep { CLOSE_SLATE, CLOSE_SETTINGS_PAGE, TO_CAMERA, CLOSE_PANEL, LEAVE }

    /** Does the next back step; false when the app should be left. */
    private fun backOnce(): Boolean {
        // the viewer first (#408)
        if (tab == TAB_MEDIA && media?.closeViewer() == true) return true
        val step = backStep(slate?.isShowing == true, settings?.hasPage() == true && tab == TAB_SETTINGS, tab != TAB_CAMERA, panel.isOpen)
        Log.i(TAG, "back: $step")
        when (step) {
            BackStep.CLOSE_SLATE -> slate?.hide()
            BackStep.CLOSE_SETTINGS_PAGE -> settings?.back()
            BackStep.TO_CAMERA -> showTab(TAB_CAMERA)
            BackStep.CLOSE_PANEL -> panel.close()
            BackStep.LEAVE -> return false
        }
        return true
    }

    /** Android 13 and later deliver the back gesture here (the manifest opts in); on newer
     *  Android onBackPressed may never be called (the real-phone run: back did nothing). */
    private val backCallback by lazy {
        android.window.OnBackInvokedCallback {
            if (!backOnce() && leaveOnBack()) moveTaskToBack(true)   // leave the app, as Android does for a root screen
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!backOnce() && leaveOnBack()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    /** When the last back left nothing to close (uptime ms; 0 = not lately). */
    private var lastLeaveBack = 0L

    /** With 'Back twice to leave' (0.5.0) the first back on the bare camera screen only says so. */
    /** The tab shown now (#439). */
    internal fun tabNow() = tab

    private fun leaveOnBack(): Boolean {
        val now = SystemClock.uptimeMillis()
        if (!Prefs.bool(Prefs.BACK_TWICE) || ControlRules.backLeaves(lastLeaveBack, now)) {
            lastLeaveBack = 0
            Log.i(TAG, "back: leaving")
            return true
        }
        lastLeaveBack = now
        Log.i(TAG, "back: once more to leave")
        showToast("Back again to leave Reelmark")
        return false
    }

    private fun isVolume(keyCode: Int) = keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN

    /** What the volume keys do now (0.5.0): only on the camera screen; elsewhere the phone's volume. */
    private fun volumeAction() = if (tab == TAB_CAMERA) ControlRules.Volume.of(Prefs.str(Prefs.VOLUME_ACTION)) else ControlRules.Volume.SYSTEM

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (keyCode == KeyEvent.KEYCODE_CAMERA || keyCode == KeyEvent.KEYCODE_MEDIA_RECORD) {
            if (event.repeatCount == 0)
                pressMain()
            return true
        }
        if (isVolume(keyCode)) {
            val act = volumeAction()
            val dir = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) 1 else -1
            when (act) {
                ControlRules.Volume.SYSTEM -> return super.onKeyDown(keyCode, event)
                ControlRules.Volume.OFF -> Unit
                ControlRules.Volume.SHUTTER -> if (event.repeatCount == 0) pressMain()
                else -> volumeStep(act, dir)
            }
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
            (isVolume(keyCode) && volumeAction() != ControlRules.Volume.SYSTEM) || super.onKeyUp(keyCode, event)

    /** A volume key's step of zoom, exposure compensation, ISO or focus (held: repeated). */
    private fun volumeStep(act: ControlRules.Volume, dir: Int) {
        if (preview.cameraController == null) return
        when (act) {
            // the same zoom as a pinch and the panel (1.3.2, #505): the lens's own, else Reelmark's crop
            ControlRules.Volume.ZOOM -> when (DigitalZoom.way(canZoom(), preview.isVideoHighSpeed)) {
                DigitalZoom.Way.CAMERA -> {
                    val z = (preview.cameraController.zoom + dir).coerceIn(0, preview.maxZoom)
                    Prefs.put(Prefs.ZOOM, z)
                    preview.zoomTo(z, false, false)
                    showZoomValue(preview.getZoomRatio(z))
                }
                DigitalZoom.Way.CROP -> {
                    setDigitalZoom(DigitalZoom.keyStep(DigitalZoom.factor, dir))
                    panel.refresh()
                    showZoomValue(DigitalZoom.factor)
                }
                DigitalZoom.Way.NONE -> showToast(ControlRules.NO_ZOOM_SLOWMO)   // said, not silently ignored (#498, #508)
            }
            ControlRules.Volume.EXPOSURE -> if (preview.supportsExposures() && autoExposure()) {
                val ev = (Prefs.integer(Prefs.EV) + dir).coerceIn(preview.minimumExposure, preview.maximumExposure)
                Prefs.put(Prefs.EV, ev)
                preview.setExposure(ev)
                showToast(String.format(Locale.US, "Exposure %+.1f", ev * preview.exposureStep))
            }
            ControlRules.Volume.ISO -> {
                val cc = preview.cameraController
                val now = if (Prefs.bool(Prefs.ISO_AUTO) && cc.captureResultHasIso()) cc.captureResultIso() else Prefs.integer(Prefs.ISO)
                val iso = clampIso(ControlRules.step(ControlPanel.ISO_STOPS, now, dir))
                // a manual ISO is a manual exposure: the shutter stays where it is now
                if (Prefs.bool(Prefs.SHUTTER_AUTO) && cc.captureResultHasExposureTime())
                    Prefs.put(Prefs.EXPOSURE_NS, clampExposure(cc.captureResultExposureTime()))
                Prefs.edit().putBoolean(Prefs.ISO_AUTO, false).putBoolean(Prefs.SHUTTER_AUTO, false).putInt(Prefs.ISO, iso).apply()
                panel.applyExposureMode()
                showToast("ISO $iso")
            }
            ControlRules.Volume.FOCUS -> {
                val far = preview.minimumFocusDistance
                if (far <= 0f) return
                val cc = preview.cameraController
                val now = if (Prefs.bool(Prefs.FOCUS_AUTO) && cc.captureResultHasFocusDistance()) cc.captureResultFocusDistance() else Prefs.flt(Prefs.FOCUS_DIST)
                val d = (now + dir * far / 20f).coerceIn(0f, far)
                Prefs.edit().putBoolean(Prefs.FOCUS_AUTO, false).putFloat(Prefs.FOCUS_DIST, d).apply()
                panel.applyFocus()
                showToast(if (d <= 0.001f) "Focus ∞" else String.format(Locale.US, "Focus %.2f m", 1f / d))
            }
            else -> Unit
        }
        refreshAll()
    }

    // ------------------------------------------------------------------------------------------
    // tabs

    internal fun cameraTabVisible() = tab == TAB_CAMERA && resumed

    internal fun showTab(t: Int) {
        if (isRecording && t != TAB_CAMERA) {
            showToast("Stop recording first")
            return
        }
        val wasTab = tab
        if (t != TAB_MEDIA) media?.closeViewer()   // the viewer is Media's (#408)
        else askMediaImagesIfMissing()
        tab = t
        applySystemBars()   // hidden on the camera screen only (1.4.0, #527)
        ui.post { updateGlyphTurn() }
        SettingsScreen.applyOrientationLock(this)   // the camera screen's request is its own (#503)
        tabs.setCurrent(tabBar(t, photo.on))
        // the camera stays open behind Media and Settings (a quick return), but its picture box is
        // hidden there: its frames no longer redraw the screen ~47 times a second while the person
        // browses (1.1.6, #445). A TextureView keeps its surface while invisible, so the camera,
        // its session and the GPU pipeline go on and the picture is back at once
        previewHost.visibility = if (t == TAB_CAMERA) View.VISIBLE else View.INVISIBLE
        // the focus assist / false colour copies and the level stop there too, and start again on the
        // way back (the copies at the next draw) (1.1.8, #468)
        if (AnalysisRules.runs(true, t == TAB_CAMERA, resumed)) {
            if (wasTab != TAB_CAMERA) { ui.removeCallbacks(startLevelLater); ui.post(startLevelLater) }
        } else {
            overlay.pause()
            ui.removeCallbacks(startLevelLater)
            stopLevel()
        }
        // Back on the camera: a reopen asked for from another tab (Reset, a preset, a resolution
        // change in Settings) closed the camera but couldn't open it while the preview was hidden
        // (the engine skips opening a background preview), so open it now
        if (t == TAB_CAMERA && resumed && ::preview.isInitialized && preview.cameraController == null &&
                !preview.isOpeningCamera && hasCameraPermission() && Prefs.bool(Prefs.ONBOARDED)) {
            Log.i(TAG, "camera closed while another tab was shown; opening it again")
            preview.reopenCamera()
        }
        if (t == TAB_MEDIA) {
            val m = media ?: MediaScreen(this).also {
                it.setLandscape(landscape)
                root.addView(it.view(), root.indexOfChild(tabs))
                media = it
            }
            m.view().visibility = View.VISIBLE
            m.reload()
        } else {
            media?.view()?.visibility = View.GONE
        }
        if (t == TAB_SETTINGS) {
            val s = settings ?: SettingsScreen(this).also {
                it.setLandscape(landscape)
                root.addView(it.view(), root.indexOfChild(tabs))
                settings = it
            }
            // the panel of the mode in use, when Settings is opened (0.5.1)
            if (wasTab != TAB_SETTINGS) s.openFor(photo.on)
            s.view().visibility = View.VISIBLE
            s.refresh()
        } else {
            settings?.view()?.visibility = View.GONE
        }
        // the histogram and meters hide with the camera screen (#445: covered, they still redrew)
        refreshAll()
        refreshAccessibilityCover()
    }

    /** The views hidden from TalkBack while another screen covers them, and how each was (#250). */
    private val a11yHidden = HashMap<View, Int>()

    /** TalkBack reaches only what is on top (#250): while Media, Settings or the Slate card covers
     *  the camera screen, everything else but the tabs is hidden from it; on the camera screen
     *  everything is back as it was. */
    internal fun refreshAccessibilityCover() {
        for ((v, was) in a11yHidden) v.importantForAccessibility = was
        a11yHidden.clear()
        val top: View = when (tab) {
            TAB_MEDIA -> media?.view()
            TAB_SETTINGS -> settings?.view()
            else -> slate?.takeIf { it.isShowing }?.view()
        } ?: return
        for (i in 0 until root.childCount) {
            val v = root.getChildAt(i)
            if (v === top || v === tabs) continue
            a11yHidden[v] = v.importantForAccessibility
            v.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }
    }

    // ------------------------------------------------------------------------------------------
    // tools

    private fun onToolTapped(tool: Int) {
        if (tool == T_STILL) {
            stills.shoot()
            return
        }
        if (tool == T_TORCH) {
            toggleTorch()
            return
        }
        if (tool != T_SLATE) {
            panel.toggleTool(tool)
            return
        }
        panel.close()
        val s = slate ?: SlateScreen(this).also {
            it.setLandscape(landscape)
            root.addView(it.view(), root.indexOfChild(tabs))
            slate = it
        }
        s.show()
    }

    /** The torch on or off, from its own tool (1.4.3, #556); a lens with no flash says so. */
    private fun toggleTorch() {
        if (currentLens?.caps?.flash != true) {
            showToast("This lens has no torch")
            Log.i(TAG, "torch: this lens has none (#556)")
            return
        }
        val on = !Prefs.bool(Prefs.TORCH)
        Prefs.put(Prefs.TORCH, on)
        applyRequestKeys()
        Log.i(TAG, "torch ${if (on) "on" else "off"} (#556)")
        refreshTools()
        if (::panel.isInitialized) panel.refresh()
    }

    internal fun refreshTools() {
        if (!::tools.isInitialized || !::panel.isInitialized)
            return
        val order = toolOrder()
        order.forEachIndexed { i, t ->
            if (t < 0) return@forEachIndexed
            val sel = panel.openTool() == t || (t == T_TOOLS && anyMonitorToolOn()) || (t == T_LUT && colour.plan.active) ||
                    (t == T_TIMER && Prefs.integer(Prefs.PHOTO_TIMER) > 0) || (t == T_DRIVE && photo.drive() != PhotoRules.Drive.SINGLE) ||
                    (t == T_TORCH && Prefs.bool(Prefs.TORCH))
            // focus says AF or MF on its icon, so manual focus is easy to find (1.4.3, #556)
            tools.setBadge(i, if (t == T_FOCUS) ControlRules.focusBadge(Prefs.bool(Prefs.FOCUS_AUTO)) else null)
            // the torch stays tappable on a lens with none: the tap says so, as stabilisation's does
            val auto = when (t) {
                T_EV -> autoExposure()
                T_FOCUS -> Prefs.bool(Prefs.FOCUS_AUTO)
                else -> false
            }
            tools.setState(i, sel, auto)
            // no stills while takes go straight from the camera (#335)
            if (t == T_STILL) tools.setItemEnabled(i, TakeKind.stillRefusal(directNow, true,
                    Formats.Still.of(Prefs.str(Prefs.STILL_FORMAT)) != Formats.Still.DNG) == null)   // DNG stays (#361)
        }
    }

    // the level is on by default: it doesn't light the tools icon by itself
    private fun anyMonitorToolOn() = ControlPanel.TOOL_KEYS.any { it != Prefs.LEVEL_ON && Prefs.bool(it) }

    /** The tools shown, by mode and orientation (#273). */
    private fun toolOrder(): IntArray = toolOrderFor(photo.on, layLand)

    internal fun autoExposure() = Prefs.bool(Prefs.SHUTTER_AUTO) && Prefs.bool(Prefs.ISO_AUTO)

    /** Histogram / zebra / focus assist need the engine's small preview copy. */
    internal fun applyAnalysis() {
        if (!::preview.isInitialized)
            return
        val hist = Prefs.bool(Prefs.SHOW_HISTOGRAM)
        val zebra = Prefs.bool(Prefs.T_ZEBRA)
        // the engine's preview copy is for the histogram and zebras only; focus assist reads its own (#298)
        val enginePeak = OverlayDrawer.enginePeakingForTest && Prefs.bool(Prefs.T_PEAK)
        if (hist || zebra || enginePeak) preview.enablePreviewBitmap(true, false) else preview.disablePreviewBitmap()
        if (hist) preview.enableHistogram(Preview.HistogramType.HISTOGRAM_TYPE_RGB) else preview.disableHistogram()
        if (zebra) preview.enableZebraStripes(Prefs.integer(Prefs.T_ZEBRA_PCT) * 255 / 100, 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        else preview.disableZebraStripes()
        // focus assist is Reelmark's own now (#298): the engine's peaking stays off (but for the test hook)
        if (enginePeak) preview.enableFocusPeaking() else preview.disableFocusPeaking()
    }

    // ------------------------------------------------------------------------------------------
    // lens and limits

    internal fun selectLens(l: LensCatalog.Lens) {
        // one decision (LensTaps.select): nothing during a take; a tap back to the lens already
        // chosen cancels a tap waiting (#207); while a camera opens or closes (#211) the engine would ignore a
        // change, so the app changes nothing either and the tap waits (#197)
        when (lensTaps.select(l, currentLens, preview.isCameraBusy, isRecording, capturingNow())) {
            LensTaps.Action.NOTHING -> {
                if (capturingNow() && l !== currentLens) showToast("Wait for the picture to finish, then change the lens")
                return
            }
            LensTaps.Action.WAIT -> {
                Log.i(TAG, "lens ${l.describe()} tapped while a camera opens: it opens next")
                return
            }
            LensTaps.Action.OPEN_NOW -> recovery.reset()   // a camera asked for: tried afresh (#209)
        }
        currentLens = l
        saveLensId(l).putInt(Prefs.ZOOM, -1).putFloat(Prefs.APERTURE, -1f).apply()
        // keep manual values, clamped to the NEW lens's own limits (the open camera is still the
        // old one, so its limits must not be used here, #56); re-clamped once the camera is set up
        val fps = Prefs.integer(Prefs.FPS)
        if (DigitalZoom.on) setDigitalZoom(1f)   // a new lens starts at 1x (#498)
        if (LensLimits.clampToLens(l))   // a frame rate this lens can do (#39), ISO/shutter in range (#56)
            showToast(l.describe() + " can't do " + fps + " fps: using " + Prefs.integer(Prefs.FPS))
        pipelineRebuilds = 0
        applyLensOutputs()
        // a different camera opens: the last lens's keys (OIS, NR, stabilisation ...) aren't sent
        // to it; onCameraSetup makes them again from this lens's own list (#182). Only here: a
        // reopen of the same camera (a new stream size) keeps them (#184)
        CameraController2.extra_request_keys.clear()
        preview.setCamera(l.cameraIndex, l.physicalId)
        SettingsScreen.applyPreviewTransform(this)
        refreshAll()
    }

    /** Debug test hook (error_drop, #201): a camera error, and in the same message a key the app
     *  had applied is dropped, as when another app takes the camera just as the torch goes off. */
    private fun errorThenDrop() {
        val cc = preview.cameraController as? CameraController2 ?: return
        val nr = android.hardware.camera2.CaptureRequest.NOISE_REDUCTION_MODE
        CameraController2.extra_request_keys[nr] = 0
        cc.reapplyReelmarkSettings()            // the key is applied ...
        CameraController2.extra_request_keys.remove(nr)
        Log.i(TAG, "test: camera error, then a dropped key in the same message")
        cc.onError()                            // ... the camera fails ...
        cc.reapplyReelmarkSettings()            // ... and the key is given back at once
        Log.i(TAG, "test: the app is still running after the error and the dropped key")
    }

    /** What a camera error leads to: the standard stream, a reopen, or giving up (#201, #208, #209). */
    private val recovery = CameraRecovery()

    /** Lens taps made while a camera was opening (#197). */
    private val lensTaps = LensTaps<LensCatalog.Lens>()

    /** The camera that was opening is set up or failed: open a lens tapped meanwhile (#197). */
    private fun openWaitingLens(): Boolean {
        val next = lensTaps.settled(currentLens) ?: return false
        Log.i(TAG, "opening ${next.describe()}, tapped while the last camera opened")
        ui.post { selectLens(next) }
        return true
    }

    /** After a set-up: once the engine counts the camera as open, a tap that waited during the
     *  set-up is opened (#210); checked again every 100 ms for up to 2 s (the decision is
     *  LensTaps.afterSetUp, unit-tested, #222). */
    private fun settleAfterSetup(tries: Int) {
        ui.post {
            when (lensTaps.afterSetUp(preview.isCameraBusy, tries)) {
                LensTaps.AfterSetUp.CHECK_AGAIN -> ui.postDelayed({ settleAfterSetup(tries + 1) }, 100)
                LensTaps.AfterSetUp.OPEN -> openWaitingLens()
                LensTaps.AfterSetUp.DONE -> Unit
            }
        }
    }

    /** Whether the engine's open camera reports ranges of its own (they narrow the lens's). */
    private fun cameraOpen() = ::preview.isInitialized && preview.cameraController != null

    internal fun isoMin(): Int {
        val lo = currentLens?.isoMin ?: 100
        return if (cameraOpen() && preview.supportsISORange()) maxOf(lo, preview.minimumISO) else lo
    }

    internal fun isoMax(): Int {
        var hi = currentLens?.isoMax ?: 800
        if (cameraOpen() && preview.supportsISORange())
            hi = minOf(hi, preview.maximumISO)
        return maxOf(hi, isoMin())
    }

    internal fun expMin(): Long {
        val lo = currentLens?.expMin ?: 100_000L
        return if (cameraOpen() && preview.supportsExposureTime()) maxOf(lo, preview.minimumExposureTime) else lo
    }

    /** Longest shutter: the lens limit, and never longer than one frame at the chosen frame rate. */
    internal fun expMax(): Long {
        var hi = currentLens?.expMax ?: 100_000_000L
        if (cameraOpen() && preview.supportsExposureTime())
            hi = minOf(hi, preview.maximumExposureTime)
        // photos may expose as long as the lens allows (#273); clips and stacked long exposures
        // not longer than a frame
        if (photo.wantsVideoSession())
            hi = minOf(hi, 1_000_000_000L / maxOf(1, Prefs.integer(Prefs.FPS)))
        return maxOf(hi, expMin())
    }

    internal fun clampIso(iso: Int) = maxOf(isoMin(), minOf(isoMax(), iso))

    internal fun clampExposure(ns: Long) = maxOf(expMin(), minOf(expMax(), ns))

    /** Before a camera opens: the recording pipeline's stream size and lens correction for it. */
    internal fun applyLensOutputs() {
        val l = currentLens ?: return
        recorder.unprepare()
        // the camera reopens: a direct take's released surface must not go into its session (#332);
        // the pipeline's goes in, and the next prepare decides again
        if (directNow || ownDirectSurface != null) {
            dropDirect("camera reopened")
            if (resumed) publishPipelineSurface()
        }
        // the clip's long side at this lens and resolution, as found last time (#113); none if a
        // larger stream failed to configure here before (#133)
        val need = if (Prefs.sp.getBoolean(needKey(l) + "_failed", false)) 0 else Prefs.sp.getInt(needKey(l), 0)
        val fps = Prefs.integer(Prefs.FPS)
        val aspect = Prefs.sp.getFloat(lensKey(l), 0f)
        if (aspect <= 0 || !l.matchStream(aspect.toDouble(), need, fps))   // the shape the preview used last time
            l.chooseFor(need, fps)
        pipeline.setInputSize(l.streamW, l.streamH)
        CameraController2.distortion_correction_mode = LensCatalog.correctionMode(l.distortionCorrection, Prefs.bool(Prefs.LENS_CORR))
        // HLG 10-bit from the camera only where an HLG clip can really be recorded: the lens and
        // Android offer it, and the GPU tags HLG on 10-bit surfaces and hasn't refused it (#205).
        // Before the pipeline is up that isn't known: none, and the first prepare asks for it
        // (matchRecordedCodec) if the clip will really be HLG
        CameraController2.dynamic_range_profile = if (forceHlgProfileForTest || Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)) == Formats.VideoCodec.HDR_HLG &&
                l.hlg10 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&   // one key, not the whole list (#194)
                pipeline.isOk && pipeline.hlgSurfaces && pipeline.tenBitAvailable && !ClipRecorder.hlgSurfaceRefused) LensCaps.HLG10 else 0L
    }

    /** The clip sizes already reported as not fillable, so the message shows once each. */
    private val toldUnfilled = HashSet<String>()

    // ------------------------------------------------------------------------------------------
    // readouts

    internal fun refreshReadouts() {
        if (!::readouts.isInitialized)
            return
        val cc = if (::preview.isInitialized) preview.cameraController else null
        val rec = ::preview.isInitialized && isRecording
        val l = currentLens
        val fps = Prefs.integer(Prefs.FPS)

        cells[C_LENS].value = if (l != null) "${l.equivMm}mm" else "--"
        cells[C_LENS].enabled = !rec
        if (photo.on) {
            // photos have no frame rate: the cell shows exposure compensation (#273)
            val step = if (::preview.isInitialized && cc != null && preview.supportsExposures()) preview.exposureStep else 1f / 3f
            val ev = Prefs.integer(Prefs.EV) * step
            cells[C_FPS].label = "EV"
            cells[C_FPS].value = (if (ev > 0.05f) "+" else "") + String.format(Locale.US, "%.1f", ev)
            cells[C_FPS].enabled = autoExposure()
        } else {
            cells[C_FPS].label = "FPS"
            // 23.976 / 29.97 when fractional rates are on (#299)
            cells[C_FPS].value = TakeKind.rateLabel(fps, Prefs.bool(Prefs.FRACTIONAL) && !directNow)
            cells[C_FPS].enabled = !rec
        }

        val shAuto = Prefs.bool(Prefs.SHUTTER_AUTO)
        val exp = if (shAuto && cc != null && cc.captureResultHasExposureTime()) cc.captureResultExposureTime()
        else clampExposure(Prefs.lng(Prefs.EXPOSURE_NS))
        cells[C_SHUTTER].value = shutterText(exp, fps, Prefs.bool(Prefs.SHUTTER_ANGLE))
        cells[C_SHUTTER].auto = shAuto
        cells[C_SHUTTER].locked = Prefs.bool(Prefs.SHUTTER_LOCK)

        val apPref = Prefs.flt(Prefs.APERTURE)
        val ap = when {
            apPref > 0 -> apPref
            cc != null && cc.captureResultHasAperture() -> cc.captureResultAperture()
            else -> l?.apertures?.firstOrNull() ?: 0f
        }
        cells[C_IRIS].value = if (ap > 0) String.format(Locale.US, "f%.1f", ap) else "--"
        cells[C_IRIS].enabled = l != null && l.hasIris()

        val isoAuto = Prefs.bool(Prefs.ISO_AUTO)
        val iso = if (isoAuto && cc != null && cc.captureResultHasIso()) cc.captureResultIso() else clampIso(Prefs.integer(Prefs.ISO))
        cells[C_ISO].value = iso.toString()
        cells[C_ISO].auto = isoAuto
        cells[C_ISO].locked = Prefs.bool(Prefs.ISO_LOCK)

        val wbAuto = Prefs.bool(Prefs.WB_AUTO)
        val wbLock = Prefs.bool(Prefs.WB_LOCK)
        // on A, what the camera's auto white balance is using, smoothed (1.4.0, #526: the engine's conversion read every
        // camera's gains as 15000 K, and the tint showed the manual setting), a dash until its gains come (1.4.1, #541:
        // the manual value showed under the A badge)
        val (wbText, tintText) = WbEstimate.readout(wbAuto, wbSmooth, Prefs.integer(Prefs.WB_K), Prefs.integer(Prefs.TINT))
        cells[C_WB].value = wbText
        cells[C_WB].auto = wbAuto
        cells[C_WB].locked = wbLock
        cells[C_TINT].value = tintText
        cells[C_TINT].auto = wbAuto
        cells[C_TINT].locked = wbLock

        val open = if (::panel.isInitialized) panel.openCell() else -1
        cells.forEachIndexed { i, c -> c.selected = i == open }
        // one strip for all seven, sideways too: a grid in the left column or a row above the picture (#479)
        // (1.4.3, #560: TINT, which carries a badge, a little wider and LENS, which carries none, a little narrower)
        readouts.setCells(cells, shownWeights(floatArrayOf(1.0f, 0.8f, 1.35f, 1.05f, 0.95f, 1.35f, 1.0f), 0))
        // only a changed text is set: TextView.setText asks for a new layout of the whole screen
        // even for the same text, once a second from the ticker (#275)
        if (cc != null)
            setTextIfChanged(resBadge, if (photo.on) preview.currentPictureSize?.let { s ->
                val mp = s.width * s.height / 1e6
                (if (mp < 10) "%.1fMP" else "%.0fMP").format(Locale.US, mp)
            } ?: ""
            else "${preview.videoProfile.videoFrameHeight}p")
    }

    internal fun refreshAll() {
        refreshReadouts()
        refreshTools()
        if (::panel.isInitialized)
            panel.refresh()
        // the controls hidden by a touch action show only the picture, the button and the tabs (0.5.0)
        val camera = tab == TAB_CAMERA && !cleanUi
        val rec = isRecording
        // upright, the pause button takes the histogram's place during a take (0.5.1)
        histogram.visibility = visibleIf(Prefs.bool(Prefs.SHOW_HISTOGRAM) && camera && !(rec && !layLand))
        // the Photo mode has no sound, timecode or recording time (#273); hidden controls leave the
        // timecode and the meters while recording (0.5.1)
        meters.visibility = visibleIf(Prefs.bool(Prefs.SHOW_METERS) && tab == TAB_CAMERA && (!cleanUi || rec) && !photo.on)
        storage.visibility = visibleIf(Prefs.bool(Prefs.SHOW_STORAGE) && camera && !photo.on)
        timecode.visibility = if (photo.on || (cleanUi && !rec)) View.INVISIBLE else View.VISIBLE
        for (v in arrayOf<View>(readouts, tools))
            v.visibility = if (cleanUi) View.INVISIBLE else View.VISIBLE
        // sideways the backings stay with hidden controls: the timecode, meters and the show button
        // still lie on them, never bare over the picture (fill, #479)
        readoutsRight.visibility = View.GONE
        resBadge.visibility = if (layLand && !cleanUi) View.VISIBLE else View.GONE
        refreshShutter()
        battery.visibility = visibleIf(Prefs.bool(Prefs.SHOW_BATTERY) && !cleanUi && tab == TAB_CAMERA)
        meters.setReference(if (Prefs.str(Prefs.METER).endsWith("20")) -20 else -18)
        applyAnalysis()
        refreshButtons()
        root.requestLayout()
    }

    private fun visibleIf(b: Boolean) = if (b) View.VISIBLE else View.GONE

    /** Deletes an imported LUT (Settings > Manage LUTs); the one in use waits for the take to stop
     *  (1.1.8, #470). Returns whether it was deleted. */
    internal fun deleteLut(id: String): Boolean {
        LutLibrary.deleteRefusal(id, Prefs.str(Prefs.LUT), isRecording)?.let {
            Log.i(TAG, "LUT $id not deleted: $it (#470)")
            showToast(it)
            return false
        }
        if (Prefs.str(Prefs.LUT) == id) Prefs.put(Prefs.LUT, "b:rm709")
        LutLibrary.delete(id)
        colour.forget(id)   // a new file of this name loads afresh (#186)
        Log.i(TAG, "LUT $id deleted")
        return true
    }

    private fun setTextIfChanged(v: TextView, t: String) {
        if (v.text.toString() != t)
            v.text = t
    }


    /** The readouts' widths with the hidden ones at 0 (Settings > Readouts shown, B13); cells
     *  [first].. of the full row. A hidden cell takes no room, isn't drawn or tapped. */
    private fun shownWeights(w: FloatArray, first: Int): FloatArray {
        val shown = readoutsShown(Prefs.str(Prefs.READOUTS))
        return FloatArray(w.size) { if (first + it in shown) w[it] else 0f }
    }

    /** This screen's direct take's encoder surface while it is the camera's extra output (#332). */
    private var ownDirectSurface: android.view.Surface? = null

    /** Leaves the direct route (#331, #332): the camera forgets this screen's direct take's encoder
     *  surface (its recorder is released or about to be), and the flags go back to the pipeline's.
     *  Called when the Photo mode starts, the screen pauses or closes, and before a camera reopen. */
    private fun dropDirect(why: String) {
        val own = ownDirectSurface
        val wasDirect = directNow
        directNow = false
        ownDirectSurface = null
        if (own != null && CameraController2.extra_video_surface === own) CameraController2.extra_video_surface = null
        if (wasDirect || own != null) {
            CameraController2.extra_is_direct = false
            CameraController2.extra_surface_live = true
            CameraController2.dynamic_range_profile = 0L
            Log.i(TAG, "direct route left ($why): the camera no longer has the take's encoder surface")
            refreshTools()
        }
    }

    /** Debug test hook (turn_before_press): the side the phone is turned to before the press (#334). */
    internal var testTurnBeforePress = -1

    /** Debug test hook (press_again): a refused press is made once more (#368, #370). */
    internal var testPressAgain = false

    /** Takes the phone as held at [deg] now, as the orientation listener would (#334's test). */
    internal fun turnForTest(deg: Int) {
        testOrientation = deg
        Log.i(TAG, "test: the phone now held at $deg (#334)")
        directTurnCheck()
    }

    /** Debug test hook (then_photo): after the record test, the Photo mode and one JPEG in the same
     *  process, as a person would go on after a direct take (#331). */
    private var thenPhotoForTest = false

    /** The record test [path] is written: go on to the Photo mode if the hook asks (#331). */
    internal fun afterRecordTest(path: String) {
        if (!thenPhotoForTest) return
        thenPhotoForTest = false
        ui.postDelayed({
            Log.i(TAG, "test: on to the Photo mode in the same process (#331); extra surface " +
                    (if (CameraController2.extra_video_surface == null) "none" else "set") + ", direct $directNow")
            photoTestPath = "${path}_photo.json"
            testHoldMs = 500
            Prefs.edit().putString(Prefs.PHOTO_FORMAT, "jpeg").putString(Prefs.PHOTO_DRIVE, "single").apply()
            ModeSettings.switchTo(ModeSettings.Mode.PHOTO)
            modeChanged(true)
        }, 1500)
    }

    /** The name the last press gave its clip (track mode names its files after it, #297). */
    private var pressClipName: String? = null

    /** The press's turn and flip of the picture (the GPU pipeline's), for the lens file (#376, #378). */
    private var pressTurn = 0
    private var pressMirror = false
    /** The zoom when the take began (#376). */
    private var trackZoom = 1f

    /** Track mode's recorder for the take now (#297), or null. */
    private var motion: MotionTrack? = null

    /** The last take's track: its poses and the files' names (the record test reports them). */
    @Volatile internal var lastTrackRows = -1
    @Volatile internal var lastTrackName = ""

    private fun startTrack() {
        motion = null
        lastTrackRows = -1
        lastTrackName = ""
        if (!Prefs.bool(Prefs.TRACK) || photo.on) return
        val s = recorder.lastStartedSpec ?: return
        if (!TrackRules.applies(s.captureRate, s.fps)) {
            Log.i(TAG, "track mode: not for slow motion or timelapse (clip time isn't real time)")
            return
        }
        trackZoom = try { preview.zoomRatio } catch (_: RuntimeException) { 1f }
        motion = MotionTrack(this, { recorder.firstFrameStampNs() }, { recorder.pausedTotalNs() }, { recorder.isPaused },
                s.fps, s.fractional) { ns -> recorder.frameAtNs(ns) }.also { it.start() }
    }

    /** Saves the take's poses and its lens's intrinsics beside [clipName] (#297). */
    private fun finishTrack(clipName: String?, clipUri: Uri? = null) {
        val m = motion ?: return
        motion = null
        val s = recorder.lastStartedSpec
        val l = currentLens
        val pl = pipelineOrNull()
        val direct = s?.direct == true
        val front = l?.front == true
        val so = l?.sensorOrientation ?: 90
        // a take straight from the camera: the camera's frame as recorded, turned by its tag; through
        // the GPU pipeline: the stream turned by the camera (sensor orientation, the front mirror),
        // then by the press's turn and flip, cropped to the clip's share (#376, #378)
        val i = if (s == null) null else if (direct) {
            val q = s.rotation % 180 == 90
            MotionTrack.intrinsics(l?.chars, l?.focalMm ?: 0f, trackZoom, s.width, s.height,
                    if (q) s.height else s.width, if (q) s.width else s.height, 1.0, 1.0, s.rotation, false, 0, false, front, so)
        } else {
            // the share from the press's turn, as the clip's crop (#402)
            val share = if (pl != null) TrackRules.pressShare(s.width, s.height, pl.inputWidth, pl.inputHeight, pressTurn) else 1f to 1f
            MotionTrack.intrinsics(l?.chars, l?.focalMm ?: 0f, trackZoom, pl?.inputWidth ?: s.width, pl?.inputHeight ?: s.height,
                    s.width, s.height, share.first.toDouble(), share.second.toDouble(), so, front, pressTurn, pressMirror, front, so)
        }
        val json = if (i == null) "{}\n" else TrackRules.json(i, l?.describe() ?: "", s?.fps ?: 24, s?.fractional == true)
        if (m.failed) Log.w(TAG, "track mode: the poses stopped early (a write failed); what was written is saved (#377)")
        lastTrackRows = m.rows
        lastTrackName = clipName ?: ""
        Thread({ m.finish(clipName, json, clipUri) }, "rm-track-save").start()
    }

    /** A Photo capture, long exposure, interval run or DNG still is under way: the lens can't
     *  change now (#336). */
    internal fun capturingNow(): Boolean = photo.capturing || stills.wantRaw ||   // not background saves (#364)
            (::preview.isInitialized && preview.isTakingPhoto)

    /** Lays the screen out again (a Settings change to the layout, B13; a panel opened or closed
     *  moves the pause button, #339). */
    internal fun relayout() = root.requestLayout()

    // ------------------------------------------------------------------------------------------
    // recording

    // Recording state, kept on the UI thread (#31): the recorder thread reports back through
    // onStarted / onStopped / onStartFailed / onIdle, and presses in between are decided here.
    internal var recState = RecState.IDLE
        private set

    private fun setRecState(s: RecState) {
        recState = s
        if (s == RecState.STOPPING) takeMeterToIdle()   // the meter falls to the live level at the stop press (1.4.3, #551)
        record.set(s == RecState.STARTING || s == RecState.RECORDING, warnDrop && s == RecState.RECORDING)
        record.alpha = if (s == RecState.STOPPING) 0.5f else 1f
    }

    /** True from the press that starts a clip until that clip is finished: the camera, lens,
     *  tabs and settings that would disturb it stay locked. */
    internal val isRecording get() = recState.busy

    /** The shape of the take being recorded, kept for its whole length; null when idle. */
    private var recordingVertical: Boolean? = null

    /** Whether the phone is held upright now (the motion sensor, else the screen). */
    internal fun heldUpright() = ClipShape.heldUpright(effectiveOrientation(), landscape)

    /** How the phone counts as held: a test's, else the motion sensor, else the rotate button's choice (1.2.2, #488). */
    internal fun effectiveOrientation() = ClipShape.lockedDeg(Prefs.integer(Prefs.REC_LOCK),
            ClipShape.effectiveDeg(Prefs.integer(Prefs.ROTATE_TO), testOrientation, deviceOrientation))

    /** The recording direction lock changed (1.4.0, #536): the clip's shape, the picture's turn, the next take and the
     *  lock's mark on the picture follow; the controls still turn with the phone. */
    internal fun recLockChanged() {
        val lock = Prefs.integer(Prefs.REC_LOCK)
        Log.i(TAG, "recording direction ${ClipShape.lockTitle(lock)} (#536)")
        refreshRecLockMark()
        clipShapeChanged()
        if (::preview.isInitialized && preview.cameraController != null) keepPictureUpright()
        refreshAll()
    }

    /** Where the lock's mark points on the screen: the clip's up as the phone is held for it (null: not locked). */
    internal fun refreshRecLockMark() {
        val lock = Prefs.integer(Prefs.REC_LOCK)
        overlay.recLockUp = if (lock in 0..3) GlyphTurn.target(ClipShape.deviceDegFor(lock), 90 * (display?.rotation ?: 0)) else null
        overlay.recLockTitle = ClipShape.lockShort(lock)
        // debug (1.4.1, #542): where the arrow points, for the emulator's check against the clip
        if (BuildConfig.DEBUG && lock in 0..3)
            Log.i(TAG, "lock mark (#542): lock $lock, the clip's up ${overlay.recLockUp?.toInt()} degrees clockwise on the screen (display ${90 * (display?.rotation ?: 0)})")
    }

    /** Debug test hook (test_orientation): the phone taken to be held this way (90: sideways), so a
     *  phone lying on a table records a sideways take (phone-test, 0.5.1). */
    private var testOrientation = -1

    /** Debug (test_corner_px, 1.4.0): rounded corners of this radius laid out for, as a phone's (the emulator has none). */
    private var testCornerPx = 0

    /** Whether the clip is vertical (9:16): Settings > Clip shape, by default as the phone is
     *  held (the real-phone run's highest finding); a take keeps the shape it started with. */
    internal fun clipVertical(): Boolean = recordingVertical
            ?: TakeKind.boxVertical(directNow && !photo.on, directRotationOrZero(),
                    ClipShape.vertical(ClipShape.Mode.of(Prefs.str(Prefs.CLIP_SHAPE)), effectiveOrientation(), landscape))

    /** A direct take's tag now, for the box before the press (#362); 0 before the lens is known. */
    private fun directRotationOrZero(): Int = if (currentLens == null) 0 else directRotation()

    /** The picture box stands upright: a vertical clip, or in Photo the phone held upright (#273). */
    internal fun frameVertical(): Boolean = if (photo.on) heldUpright() else clipVertical()

    /** The picture box's long side over its short side: the photo's shape, or 16:9. */
    // the take's real shape: slow motion is the camera's 16:9, whatever frame is chosen (1.3.2, #508)
    private fun frameRatio(): Float = if (photo.on) photo.aspect().ratio.toFloat()
    else AspectRules.takeRatio(videoRatio(), ::preview.isInitialized && preview.isVideoHighSpeed).toFloat()

    /** The video frame's shape, long side over short (1.3.1, #494): 16:9, a cinema shape or the custom ratio. */
    internal fun videoRatio(): Double = AspectRules.videoRatio(Prefs.str(Prefs.VIDEO_FRAME), Prefs.str(Prefs.VIDEO_FRAME_CUSTOM))

    /** The video frame's shape changed (1.3.1, #494): the picture box, the frame lines and the next take follow. */
    internal fun frameChanged() {
        Log.i(TAG, "video frame ${AspectRules.label(videoRatio())} (#494)")
        applyOrientation()
        root.requestLayout()
        prepareRecorder()
    }

    /** The long side the chosen resolution asks for (1920 for 1080p, 3840 for 4K). */
    private fun wantedLong(): Int {
        val vp = preview.videoProfile
        return maxOf(320, maxOf(vp.videoFrameWidth, vp.videoFrameHeight) / 16 * 16)
    }

    /** The shape last laid out and prepared, to notice a change (a turn, the setting). */
    private var shapeShown: Boolean? = null

    /** The phone was turned, the screen turned or the setting changed: when the clip's shape
     *  changes, the picture and the controls are laid out for it and the next clip prepared. */
    internal fun clipShapeChanged() {
        val v = frameVertical()
        if (v == shapeShown) return
        shapeShown = v
        Log.i(TAG, (if (photo.on) "photo shape now ${if (v) "upright" else "sideways"} ${photo.aspect().title}"
        else "clip shape now ${if (v) "vertical 9:16" else "landscape 16:9"}") + " (held ${if (heldUpright()) "upright" else "sideways"})")
        applyOrientation()
        root.requestLayout()
        if (::preview.isInitialized && preview.cameraController != null)
            keepPictureUpright()
        prepareRecorder()
    }

    /** What the next clip looks like (size, rate, codec, sound, proxy), from the settings and
     *  the camera's video profile. The clip is 16:9 or 9:16 (ClipShape), the full picture of
     *  that shape, never a small part of it scaled up (the real-phone run). */
    /** The next take goes straight from the camera to the encoder (#261, #162). */
    internal fun directTake(): Boolean {
        val codec = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC))
        val highSpeed = ::preview.isInitialized && preview.isVideoHighSpeed
        return TakeKind.direct(photo.on, highSpeed, codec, colour.plan.mode == ColourPlan.Mode.NONE,
                Prefs.bool(Prefs.DIRECT_OK), pipeline.tenBitAvailable, pipeline.hlgSurfaces && !ClipRecorder.hlgSurfaceRefused, directForTest,
                // Reelmark's zoom (#498) and a frame other than 16:9 (#494) are both the pipeline's crop
                lapse = (Prefs.str(Prefs.LAPSE_S).toDoubleOrNull() ?: 0.0) > 0, zoomed = DigitalZoom.on || AspectRules.cropped(videoRatio()))
    }

    /** Reelmark's own zoom (1.3.0, #498), where the lens can't zoom itself: the preview, a take under way
     *  and the next pictures follow; a direct take prepared for 1x is prepared again through the pipeline. */
    internal fun setDigitalZoom(f: Float) {
        val wasOn = DigitalZoom.on
        val before = DigitalZoom.factor
        // slow motion comes straight from the camera, uncropped: no crop then (1.3.2, #508)
        val now = DigitalZoom.set(if (::preview.isInitialized && preview.isVideoHighSpeed) 1f else f)
        if (now == before) return
        colour.zoomChanged()
        recorder.zoomChanged()
        if (wasOn != DigitalZoom.on && !isRecording) prepareRecorder()
        Log.i(TAG, String.format(Locale.US, "zoom %.1fx: Reelmark's crop in the pipeline and on saving, %s can't zoom itself (#498)",
                now, currentLens?.describe() ?: "the lens"))
    }

    /** Pinching the picture on a lens that can't zoom itself: Reelmark's zoom (1.3.0, #498). */
    private val digitalPinch by lazy {
        android.view.ScaleGestureDetector(this, object : android.view.ScaleGestureDetector.SimpleOnScaleGestureListener() {
            private var f = 1f
            override fun onScaleBegin(d: android.view.ScaleGestureDetector): Boolean {
                f = DigitalZoom.factor
                return true
            }
            override fun onScale(d: android.view.ScaleGestureDetector): Boolean {
                f = (f * d.scaleFactor).coerceIn(1f, DigitalZoom.MAX)
                setDigitalZoom(f)
                panel.refresh()
                showZoomValue(DigitalZoom.factor)
                return true
            }
        })
    }

    /** A direct take's orientation tag: the turn from the camera's own frame to upright. */
    private fun directRotation(): Int {
        val l = currentLens
        val sensor = l?.sensorOrientation ?: 90
        val rot = recordRotation()
        return if (l?.front == true) (sensor - rot + 360) % 360 else (sensor + rot) % 360
    }

    private fun recordSpec(): ClipRecorder.Spec {
        val vp = preview.videoProfile
        val direct = directTake()
        val vertical = clipVertical()
        // a direct take is the camera's full frame at the chosen resolution, turned by its tag
        val size = if (direct) maxOf(vp.videoFrameWidth, vp.videoFrameHeight) to minOf(vp.videoFrameWidth, vp.videoFrameHeight)
        else ClipShape.size(wantedLong(), pipeline.inputWidth, pipeline.inputHeight, heldUpright(), vertical, videoRatio())
        val ow = maxOf(size.first, size.second)
        val oh = minOf(size.first, size.second)
        val camFps = Prefs.integer(Prefs.FPS)
        val highSpeed = preview.isVideoHighSpeed
        val (captureRate, fps) = TakeKind.rates(camFps, highSpeed, Prefs.integer(Prefs.SLOWMO_PLAY),
                if (highSpeed) 0.0 else Prefs.str(Prefs.LAPSE_S).toDoubleOrNull() ?: 0.0)
        val sound = TakeKind.withSound(captureRate, fps)
        val area = ow.toDouble() * oh / maxOf(1.0, vp.videoFrameWidth.toDouble() * vp.videoFrameHeight)
        val channels = if (Prefs.str(Prefs.CHANNELS) == "mono") 1 else 2
        val rate = Prefs.str(Prefs.SAMPLE_RATE)
        return ClipRecorder.Spec(
                width = if (vertical && !direct) oh else ow,
                height = if (vertical && !direct) ow else oh,
                fps = fps,
                direct = direct,
                rotation = if (direct) directRotation() else 0,
                captureRate = captureRate,
                hlgCamera = currentLens?.hlg10 == true && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !highSpeed,
                // a fractional rate through the pipeline only: a take straight from the camera keeps
                // the camera's own timing (#299)
                fractional = Prefs.bool(Prefs.FRACTIONAL) && !direct && !highSpeed && captureRate == camFps.toDouble(),
                tenBitCamera = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !highSpeed &&
                        currentLens?.caps?.let { TakeKind.tenBitCamera(it.dynamicRange) } == true,
                // "auto": the camera profile's bitrate scaled to the clip; "bpp": from the picture
                // size, rate and codec (0.5.0); else the chosen Mbit/s
                bitrate = if (Prefs.str(Prefs.BITRATE) == "bpp") ControlRules.bppBitrate(ow, oh, fps, Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)))
                else Formats.bitrate(Prefs.str(Prefs.BITRATE),
                        (vp.videoBitRate * area * fps / maxOf(1, vp.videoFrameRate)).coerceIn(2_000_000.0, 200_000_000.0).toInt()),
                // HEVC wanted; whether the phone can encode it is decided on the recorder thread, never
                // here on the UI thread (#115), and never silently H.264 for an early press (#136)
                codec = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)),
                cameraId = currentLens?.cameraId ?: "",
                // no sound in a timelapse or slowed slow motion: it wouldn't match the picture
                audio = app.getRecordAudioPref() && sound,
                audioSource = audioSource(),
                channels = channels,
                // "auto": the camera profile's rate, but never below CD quality (the emulator's profile says 8 kHz)
                sampleRate = if (rate == "auto") (if (vp.audioSampleRate >= 44100) vp.audioSampleRate else 48000) else rate.toInt(),
                audioBitrate = if (vp.audioBitRate > 0) maxOf(vp.audioBitRate, 96000 * channels) else 192000,
                mic = Microphones.chosen(this),
                proxy = Prefs.bool(Prefs.PROXY))
    }

    /** Keep the next clip prepared, so the record button starts at once. */
    internal fun prepareRecorder() {
        // slow motion comes straight from the camera, uncropped: Reelmark's zoom goes back to 1x (1.3.2, #508)
        if (::preview.isInitialized && preview.isVideoHighSpeed && DigitalZoom.on) {
            setDigitalZoom(1f)
            showToast(ControlRules.NO_ZOOM_SLOWMO)
        }
        // nothing is recorded in the Photo mode: no encoder or microphone held for it (#273)
        if (photo.on) {
            if (::recorder.isInitialized && !isRecording) recorder.unprepare()
            return
        }
        if (!::recorder.isInitialized || !cameraOpen() || !resumed || isRecording ||
                !pipeline.isOk)   // quietly wait for the GL pipeline (#85)
            return
        // straight from the camera, or through the pipeline (#261, #162)
        val direct = directTake()
        if (direct != directNow) {
            directNow = direct
            Log.i(TAG, if (direct) "takes now go straight from the camera to the encoder (${TakeKind.DIRECT_NOTE})"
            else "takes go through the GPU pipeline again")
            if (direct && !directToldHere) {
                directToldHere = true
                // one note, so nothing hides it (#369)
                val note = TakeKind.directNote(preview.isVideoHighSpeed, ClipShape.Mode.of(Prefs.str(Prefs.CLIP_SHAPE)) == ClipShape.Mode.AUTO)
                Log.i(TAG, "note: $note")
                showToast(note)
            }
            if (!direct) leaveDirect()
            refreshTools()   // the Still tool greys out while direct (#335)
            clipShapeChanged()   // the box follows the direct take's tag before the press (#362)
        }
        if (direct) {
            prepareDirect()
            return
        }
        // bit depth and HLG10 as the clip will really be recorded (#204, #205); the clip is
        // prepared once the rebuilt screen or the reopened camera is up
        if (matchRecordedCodec())
            return
        recorder.setLocation(app.getLocation())
        val s = recordSpec()
        lastSpec = s
        recorder.prepare(s)   // the readout picks the new spec up at its next tick
    }

    /** Takes go straight from the camera to the encoder now (#261, #162). */
    @Volatile internal var directNow = false
        private set

    /** The direct route's note was shown on this screen (a pause no longer repeats it). */
    private var directToldHere = false

    /** Debug test hook (direct): every take straight from the camera, whatever the codec. */
    private var directForTest = false

    /** A direct take: HLG10 asked of the camera for an HLG clip where the lens gives it, then the
     *  take prepared; its surface comes back in onDirectSurface and goes into the session. */
    private fun prepareDirect() {
        // every direct take is decided from the encoder list (#226; #347: an 8-bit or slow-motion
        // one too, which built it on the UI thread at a cold start): until rm-codecs has built it,
        // nothing is prepared, and its post prepares
        if (ClipRecorder.encoderListOrNull() == null) {
            if (!codecDecisionWaiting) Log.i(TAG, "direct take waits for the encoder list: nothing prepared yet (#226)")
            codecDecisionWaiting = true
            return
        }
        recorder.setLocation(app.getLocation())
        val s = recordSpec()
        // the camera is asked for the 10-bit picture the take really records (0.5.2, real-phone
        // run 3: a "10-bit" direct take held the camera's 8-bit picture, "dynamic range 0"): its
        // recommended 10-bit profile for HEVC 10-bit, HLG10 for HLG; none if the encoder can't
        // take the 10-bit clip and it falls back to 8 bits
        val caps = currentLens?.caps
        val real = ClipRecorder.directCodec(s) ?: Formats.VideoCodec.H264
        CameraController2.dynamic_range_profile = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && caps != null)
            TakeKind.directRange(real, preview.isVideoHighSpeed, caps.dynamicRange, caps.recommended10Bit) else 0L
        lastSpec = s
        recorder.prepare(s)
    }

    /** Back to the pipeline: its surface is the session's extra output again, fed always. */
    private fun leaveDirect() {
        CameraController2.extra_is_direct = false
        CameraController2.extra_surface_live = true
        ownDirectSurface = null
        publishPipelineSurface()
        val cc = cameraControllerOrNull() as? CameraController2 ?: return
        if (!sessionUsesPipeline() && photo.wantsVideoSession()) {
            Log.i(TAG, "session rebuilt for the pipeline after direct takes")
            cc.rebuildSessionForReelmark()
        }
    }

    /** A direct take is prepared: its encoder surface becomes the session's extra output (not fed
     *  until the press), and the session is built again with it while nothing records (#261). */
    private fun onDirectSurface(surface: android.view.Surface) {
        if (!directNow || isRecording || !resumed) return
        CameraController2.extra_is_direct = true
        CameraController2.extra_surface_live = false
        CameraController2.extra_video_surface = surface
        ownDirectSurface = surface
        val cc = cameraControllerOrNull() as? CameraController2 ?: return
        val t0 = SystemClock.uptimeMillis()
        val ok = cc.rebuildSessionForReelmark()
        Log.i(TAG, "session rebuilt for a direct take: $ok in ${SystemClock.uptimeMillis() - t0} ms (high speed ${preview.isVideoHighSpeed}, " +
                "dynamic range ${CameraController2.dynamic_range_profile})")
    }

    /** The prepared clip's size line ("50 Mb/s · 377 MB/min · 23 GB/h"), or null before one is. */
    internal fun sizeLine(): String? = lastSpec?.let { ControlRules.sizeLine(it.bitrate, if (it.audio) it.audioBitrate else 0) }

    /** The spec last prepared: what the storage readout's time left is worked out from (#170). */
    private var lastSpec: ClipRecorder.Spec? = null

    /** Clockwise turn that makes the camera picture upright for the way the phone is held now,
     *  and whether to mirror it; the same as the preview shows. */
    internal fun recordRotation(): Int {
        // The camera's own transform already shows the picture upright (and, for front cameras,
        // mirrored) in the phone's natural orientation, so back and front turn the same way.
        // Checked on the emulator in portrait and both landscape directions (2026-12-22).
        // The turn follows how the phone is physically held (motion sensor), so clips are
        // upright even with the system rotation lock on (#38); the display rotation is the
        // fallback until the sensor has reported.
        var rot = effectiveOrientation()
        if (rot < 0)
            rot = (360 - 90 * (display?.rotation ?: 0)) % 360
        if (Prefs.bool(Prefs.FLIP))
            rot = (rot + 180) % 360
        return rot
    }

    /** The big button, a volume key or the camera key: a picture in the Photo mode, a take in Video. */
    internal fun pressMain() {
        if (photo.on) {
            if (tab == TAB_CAMERA) photo.shutter()
        } else toggleRecording()
    }

    /** Switches between Photo and Video (#273): each keeps its own settings (ModeSettings), the
     *  engine changes between its photo and video sessions, and the screen its controls. */
    internal fun setMode(m: ModeSettings.Mode) {
        if (ModeSettings.current() == m) return
        if (isRecording) {
            showToast("Stop recording first")
            return
        }
        if (photo.busy) {
            photo.cancel()
            if (photo.busy) {
                showToast("Still saving the last pictures")
                return
            }
        }
        if (aeAfLocked) releaseAeAf()
        panel.close()
        ModeSettings.switchTo(m)
        Log.i(TAG, "mode: ${m.title}")
        modeChanged(true)
    }

    /** The mode or a Photo setting that changes the session changed: the engine's session, the
     *  pipeline surface, the colour plan and the screen follow. [reopen]: the session must be
     *  rebuilt even if photo/video stays (RAW on or off, another picture size). */
    /** Whether the session last built has the Photo mode's RAW stream (CineAppInterface.getRawPref). */
    @Volatile internal var rawInSession = false

    internal fun modeChanged(reopenAsked: Boolean) {
        // a drive or count that turns RAW off or on (#329) needs another session, as a format does
        val reopen = reopenAsked || (photo.on && photo.format().raw != rawInSession)
        recorder.unprepare()
        // the Photo session never carries a direct take's (released) surface (#331)
        if (photo.on) dropDirect("the Photo mode")
        LensLimits.clampToLens(currentLens)
        applyTint()
        publishPipelineSurface()
        colour.refresh()
        shapeShown = null
        applyOrientation()
        if (::preview.isInitialized && preview.cameraController != null) {
            if (preview.isVideo != app.isVideoPref()) preview.switchVideo(false, false)
            else if (reopen) preview.reopenCamera()
            else preview.setupBurstMode()
        }
        refreshAll()
        startAudio()   // the meter listens in Video only
        tabs.setCurrent(tabBar(tab, photo.on))
        root.requestLayout()
    }

    /** The shutter button's look and name, and the countdown on the picture. */
    internal fun refreshShutter() {
        if (!::record.isInitialized) return
        if (photo.on) {
            // a still being taken shows a busy ring, not the stop square (1.4.0, #534)
            record.setPhoto(true, PhotoRules.shutterLook(photo.state, photo.holdActive), photo.banner())
            record.contentDescription = when (photo.state) {
                PhotoMode.State.COUNTDOWN -> "Cancel the self-timer"
                PhotoMode.State.INTERVAL -> "Stop the interval pictures"
                PhotoMode.State.STACKING -> "End the long exposure"
                else -> photo.describe()
            }
        } else {
            record.setPhoto(false, PhotoRules.ShutterLook.READY, null)
        }
        overlay.banner = if (photo.on) photo.banner() else null
        if (::preview.isInitialized) preview.view?.invalidate()
    }

    internal fun toggleRecording() {
        when (recState) {
            RecState.STOPPING -> return   // the clip is being finished; this press is ignored
            RecState.STARTING, RecState.RECORDING -> {
                // stop; while starting, the stop is queued after the start on the recorder thread
                recorder.stop()
                setRecState(RecState.STOPPING)
                return
            }
            RecState.IDLE -> Unit
        }
        if (preview.cameraController == null || tab != TAB_CAMERA)
            return
        // a "stop" press that comes just after the clip stopped by itself (size limit, full
        // storage) must not start a new clip
        if (SystemClock.uptimeMillis() - autoStopUptime < 1000)
            return
        if (!pipeline.isOk) {
            showToast(if (pipeline.isFailed) "Recording isn't available: the video pipeline could not start"
            else "The camera is still starting; try again in a moment")   // (#85)
            return
        }
        if (codecDecisionWaiting) {
            // nothing is prepared until the codec is decided (#226)
            val why = "The camera is still starting; try again in a moment"
            Log.i(TAG, "press refused: $why (the codec decision waits for the encoder list)")
            lastPressRefusal = why
            showToast(why)
            return
        }
        // the reserve, and the proxy bytes ended takes still have to write out (#88, #256)
        if (ClipRecorder.storageFull(ClipRecorder.freeBytes(), recorder.pendingProxyBytes())) {
            Log.i(TAG, "press refused: the storage is full (${ClipRecorder.freeBytes() / 1_000_000} MB free, " +
                    "${recorder.pendingProxyBytes() / 1000} KB of proxy still to write, #256)")
            lastPressRefusal = "The storage is full"
            showToast("The storage is full")   // no tiny clip that stops at once (#88)
            return
        }
        // a direct take prepared for another way up is prepared again first (#334)
        lastSpec?.takeIf { directNow && it.direct && TakeKind.directNeedsPrepare(it.rotation, directRotation(), false) }?.let {
            Log.i(TAG, "press refused: the direct take is prepared again for how the phone is held now (#334)")
            lastPressRefusal = "Turning the take: press again"
            showToast("Turning the take: press again")
            directTurnCheck()
            return
        }
        // a direct take whose new surface hasn't reached the camera's session yet (after a turn or
        // the last take's stop): the press waits, nothing is thrown away (#359)
        if (directNow) {
            val prepared = recorder.preparedDirectSurface
            val why = recorder.lastDirectFailure
            val refusal = when (TakeKind.directPress(prepared != null, TakeKind.directStartable(prepared, CameraController2.last_session_extra),
                    recorder.building, why)) {
                TakeKind.DirectPress.START -> null
                TakeKind.DirectPress.WAIT_AND_REBUILD -> {
                    // its surface offered to the session again, if the last rebuild didn't take it (#370)
                    prepared?.let { onDirectSurface(it) }
                    "Preparing the take: press again"
                }
                TakeKind.DirectPress.REPREPARE -> {
                    prepareRecorder()   // nothing prepared nor in flight: prepared again (#370)
                    "Preparing the take: press again"
                }
                TakeKind.DirectPress.FAILED -> {
                    recorder.lastDirectFailure = null
                    prepareRecorder()
                    "The take couldn't be prepared ($why): press again"
                }
            }
            if (refusal != null) {
                Log.i(TAG, "press refused: $refusal (#359, #370)")
                lastPressRefusal = refusal
                showToast(refusal)
                return
            }
        }
        if (!directNow && !sessionUsesPipeline()) {
            // the camera session doesn't feed the recording pipeline (#33): a take would have
            // no picture and take seconds to give up
            showToast("Recording isn't available with this camera setting")
            return
        }
        // whether this take really has a proxy: the recorder drops one it can't prepare, so the
        // press rule, the notes and the proxy's look go by the prepared take (#215)
        val hasProxy = !directNow && TakeProxy.atPress(recorder.preparedProxy, Prefs.bool(Prefs.PROXY))
        // 'Look in clip' records the look from the first frame: not before the GPU has it (#160);
        // a direct take has no look at all
        if (!directNow) colour.pressRefusal(hasProxy)?.let {
            Log.i(TAG, "press refused: $it")
            lastPressRefusal = it
            showToast(it)
            return
        }
        val pressUptime = SystemClock.uptimeMillis()
        resetFrameWatch()
        partsSaved = 0
        lastClipFrames = 0
        // every file of this take gets these notes (#106), with its colour: the LUT and how it
        // was used (Media shows it)
        val plan = colour.plan
        pressSlate = SlateScreen.snapshot().apply {
            put("colour", plan.mode.key)
            // a LUT is named only when it is really on the GPU (#160)
            put("lut", if (plan.active && colour.lutUploaded()) plan.lutId ?: "" else "")
            put("colour_note", colour.noteForPress(hasProxy))
            pressHadProxy = hasProxy
            pressNoteNoProxy = colour.noteForPress(false)
            // what the proxy carries (#212): the LUT id, or "" for the clip's own picture
            put("proxy_lut", if (hasProxy && plan.proxyLut && colour.lutUploaded()) plan.lutId ?: "" else "")
        }
        // a LUT only the proxy wants and that can't be read: the take records, its proxy without
        // the look, and says so (#214)
        colour.proxyWarning(hasProxy)?.let {
            Log.w(TAG, "proxy look dropped: $it")
            showToast(it)
        }
        setRecState(RecState.STARTING)
        audio.stop()      // hand the microphone to the recorder before it starts
        warnDrop = false
        indicator(true)
        val l = currentLens
        val sideways = l != null && l.sensorOrientation % 180 == 90
        val nw = if (sideways) pipeline.inputHeight else pipeline.inputWidth
        val nh = if (sideways) pipeline.inputWidth else pipeline.inputHeight
        val mirror = l != null && l.front && !Prefs.bool(Prefs.MIRROR_FRONT)
        // the proxy carries the look on its own with "Look in proxy" (#212); only once it is on the GPU
        val proxyLut = hasProxy && plan.proxyLut && colour.lutUploaded()
        // the take keeps the shape it was prepared in, whichever way the phone turns meanwhile
        // a direct take by its orientation tag: its frame is always the camera's landscape one (#333)
        recordingVertical = lastSpec?.let { TakeKind.playsVertical(it.width, it.height, it.direct, it.rotation) } ?: clipVertical()
        val clipName = CineAppInterface.clipName()
        pressClipName = clipName
        val rot = recordRotation()
        pressTurn = rot
        pressMirror = mirror
        recorder.start(pressUptime, nw, nh, rot, mirror, clipName, plan.active, plan.recordLut, proxyLut)
    }

    private var autoStopUptime = 0L
    /** At the press: whether the take was to have a proxy, and its note without one (#215). */
    private var pressHadProxy = false
    private var pressNoteNoProxy = ""
    @Volatile
    internal var lastPressToFrame = -1L
    @Volatile
    internal var lastPressToStart = -1L

    /** The take is over (stopped, or never started): the button, meters and next clip. */
    private fun backToIdle(warning: Boolean) {
        recordingVertical = null   // the next take follows how the phone is held again
        clipShapeChanged()
        setRecState(RecState.IDLE)
        record.set(false, warning)
        // the controls the take hid come back (0.5.1)
        if (hiddenForTake) {
            hiddenForTake = false
            cleanUi = false
        }
        refreshAll()
        refreshButtons()
        startAudio()
    }

    private val recListener = object : ClipRecorder.Listener {
        override fun onStarted(pressToStartMs: Long) {
            startTrack()   // track mode's motion and lens files (#297)
            startTakeMeter()   // the level meter during the take (#417)
            lastPressToStart = pressToStartMs
            resetFrameWatch()   // each clip watches its own frames (#58)
            // the controls step aside for the take (0.5.1), unless already hidden
            if (Prefs.bool(Prefs.HIDE_WHILE_REC) && !cleanUi) {
                cleanUi = true
                hiddenForTake = true
            }
            ui.post { refreshAll(); refreshButtons() }
            val next = recState.afterStarted()   // (if STOPPING, the queued stop follows)
            if (next != recState)
                setRecState(next)
            if (Prefs.bool(Prefs.LOCK_WB_REC) && Prefs.bool(Prefs.WB_AUTO) && preview.supportsWhiteBalanceLock() && !preview.isWhiteBalanceLocked)
                preview.toggleWhiteBalanceLock()
            panel.close()
            refreshReadouts()
            // the proxy failed to start and was dropped: the notes say what the take really has (#215)
            if (TakeProxy.rewriteNotes(pressHadProxy, recorder.startedWithProxy)) {
                pressSlate?.put("colour_note", pressNoteNoProxy)
                pressSlate?.put("proxy_lut", "")
                Log.i(TAG, "notes without the proxy: it didn't start (#215)")
            }
            Log.i(TAG, "recording started $pressToStartMs ms after press")
        }

        override fun onFirstFrame(pressToFrameMs: Long) {
            lastPressToFrame = pressToFrameMs
            Log.i(TAG, "first recorded frame $pressToFrameMs ms after press")
        }

        override fun onDirectSurface(surface: android.view.Surface) = this@CineActivity.onDirectSurface(surface)

        override fun onPaused(paused: Boolean) {
            // the frame watch starts afresh after a pause: no frames came while paused (0.5.1)
            if (!paused) resetFrameWatch()
            record.alpha = if (paused) 0.6f else 1f
            showToast(if (paused) "Paused: the take goes on in the same clip" else "Recording again")
            refreshButtons()
        }

        override fun onStopped(uri: Uri?, durationMs: Long) {
            stopTakeMeter()
            if (recState != RecState.STOPPING)
                autoStopUptime = SystemClock.uptimeMillis()   // the clip stopped by itself
            lastClipMs = durationMs
            if (preview.isWhiteBalanceLocked && !Prefs.bool(Prefs.WB_LOCK))
                preview.toggleWhiteBalanceLock()
            indicator(false)
            if (uri != null)   // the slate as it was at the press (#106)
                SlateScreen.rememberClip(uri.toString(), takeSlate(), partsSaved == 0)
            finishTrack(if (uri != null || partsSaved > 0) pressClipName else null, uri)   // #297, #379
            if (uri != null || partsSaved > 0)   // the next take gets the next number
                Prefs.put(Prefs.S_TAKE, takeSlate().optInt("take", Prefs.integer(Prefs.S_TAKE)) + 1)
            else
                showToast("The clip could not be saved")
            backToIdle(warnDrop)
            prepareRecorder()   // the next clip at once, not at the 30 s check (#114)
            if (tab == TAB_MEDIA)
                media?.reload()
        }

        override fun onStartFailed(message: String) {
            Log.i(TAG, "start failed: $message")
            showToast(message)
            indicator(false)
            backToIdle(false)   // exact: nothing is recording (#78)
            prepareRecorder()   // (#114)
        }

        override fun onIdle() {
            // a stop with nothing running (the start had failed): idle again, but only if this
            // screen is still waiting for that stop; a take pressed since is left alone (#135)
            if (recState.afterIdle() != recState)
                backToIdle(false)
            prepareRecorder()   // (#114)
        }

        override fun onPartSaved(uri: Uri, part: Int) {
            // a long take continues in a new file (#82); the finished part is a clip of its own,
            // noted with the take's press-time slate (#106) as part of the same take (#121)
            Log.i(TAG, "part $part saved: $uri")
            SlateScreen.rememberClip(uri.toString(), takeSlate(), partsSaved == 0)
            partsSaved++
            if (tab == TAB_MEDIA)
                media?.reload()
        }

        override fun onWarning(message: String) {
            Log.i(TAG, "message: $message")
            showToast(message)   // the state is not changed here (#78)
        }

        // the GPU refused HLG: camera (SDR) and pipeline set up for the real clip, then prepared (#205)
        override fun onRecordedCodecChanged() = prepareRecorder()
    }

    override fun onCameraFailed(message: String) {
        if (openWaitingLens())   // a lens tapped meanwhile opens instead (#197)
            return
        val l = currentLens
        // a larger stream chosen for this lens and resolution (#113) not yet marked failed
        val largerStream = l != null && resumed && Prefs.sp.getInt(needKey(l), 0) > 1920 &&
                !Prefs.sp.getBoolean(needKey(l) + "_failed", false)
        // the engine has closed the camera (another app took it, the camera service restarted,
        // or a reopen couldn't open it); a preview that didn't start leaves it open
        val cameraGone = ::preview.isInitialized && preview.cameraController == null
        if (!largerStream && (!cameraGone || !resumed)) {
            showToast(message)
            return
        }
        when (recovery.failed(SystemClock.uptimeMillis(), largerStream)) {
            // the larger stream first, before any plain reopen: marked failed, so every later open
            // uses the default stream instead of failing the same way, and reopened once with it
            // (#133, #208)
            CameraRecovery.Step.STANDARD_STREAM -> if (l != null) {
                Prefs.put(needKey(l) + "_failed", true)
                Log.w(TAG, "camera failed with a " + pipeline.inputWidth + "x" + pipeline.inputHeight +
                        " recording stream; falling back to the default stream")
                showToast("This camera can't stream this resolution in full here: recording with its standard stream")
                applyLensOutputs()
                preview.reopenCamera()
                watchReopen()
            }
            // open it again in a moment, twice at most in a row (#201, #208)
            CameraRecovery.Step.REOPEN -> {
                Log.w(TAG, "camera error: '$message'; opening the camera again (try ${recovery.tries})")
                showToast("$message: opening it again")
                ui.postDelayed({
                    if (resumed && preview.cameraController == null) {
                        if (failReopenForTest) preview.test_fail_open_camera = true   // test hook (#209)
                        preview.reopenCamera()
                        watchReopen()
                    }
                }, 1000)
            }
            CameraRecovery.Step.GIVE_UP -> {
                Log.w(TAG, "camera error: '$message'; not opening it again after ${recovery.tries} tries")
                showToast("The camera could not be opened again: switch lens, or leave Reelmark and come back, to try again")
            }
        }
    }

    /** After a reopen: once the engine has finished opening, a camera it couldn't open counts as
     *  a failed try (#209), so the second try and the final message follow; checked every 250 ms
     *  for up to 6 s. A camera that opens goes on to onCameraSetup as usual. */
    private fun watchReopen(tries: Int = 0) {
        ui.postDelayed({
            when {
                !resumed || preview.cameraController != null -> Unit
                preview.isCameraBusy && tries < 24 -> watchReopen(tries + 1)
                else -> {
                    preview.test_fail_open_camera = false
                    Log.w(TAG, "the camera could not be opened again")
                    onCameraFailed("The camera could not be opened")
                }
            }
        }, 250)
    }

    private fun indicator(start: Boolean) {
        val mode = Prefs.str(Prefs.INDICATOR)
        val t = tone
        if (mode.startsWith("beep") && t != null) {   // made in onResume; skipped if that failed (#57)
            try {
                t.startTone(if (start) ToneGenerator.TONE_PROP_BEEP else ToneGenerator.TONE_PROP_BEEP2, 120)
            } catch (_: RuntimeException) {
                // a cue is never worth a failed recording
            }
        }
        if (mode == "beep_flash")
            root.flash()
    }

    // ------------------------------------------------------------------------------------------
    // periodic refresh: timecode, histogram, storage, frame-rate watch

    private var lastSlow = 0L
    private var lastPrepare = 0L
    private val frameWatch = FrameWatch()

    private fun resetFrameWatch() = frameWatch.reset(SystemClock.uptimeMillis())

    private val ticker: Runnable = object : Runnable {
        override fun run() {
            val rec = recState == RecState.RECORDING
            val fps = Prefs.integer(Prefs.FPS)
            // what only the camera screen shows waits while Media or Settings covers it (#445)
            val shown = tab == TAB_CAMERA
            if (shown) timecode.set(if (rec) recorder.elapsedMs() else lastClipMs, fps, rec)
            if (shown) liveAuto()   // the auto values as the camera uses them, five times a second (1.4.0, #526)
            if (shown && histogram.visibility == View.VISIBLE)
                histogram.set(preview.histogram)
            if (rec)
                watchFrames(fps)   // the meter has its own thread during a take (#417)
            val now = SystemClock.uptimeMillis()
            if (now - lastSlow > 1000) {
                lastSlow = now
                if (shown || rec) refreshStorage(rec)
                if (rec)
                    guardStorage()
                if (shown) refreshBattery()
                if (shown && !panel.isDragging)
                    refreshReadouts()
                if (!isRecording && now - lastPrepare > 30_000) {
                    lastPrepare = now
                    prepareRecorder()   // picks up a moved GPS position (#62); cheap if unchanged
                }
            }
            ui.postDelayed(this, if (rec) 40L else 66L)
        }
    }

    /** Stops the take the app ended itself (dropped frames, full storage); a press just after
     *  is not a new clip (#88). */
    private fun autoStop(message: String) {
        autoStopUptime = SystemClock.uptimeMillis()
        recorder.stop()
        setRecState(RecState.STOPPING)
        showToast(message)
    }

    /** Flags dropped frames when clearly fewer frames than the frame rate reach the clip's encoder. */
    private fun watchFrames(fps: Int) {
        // a direct take's frames go from the camera to the encoder unseen: no count to watch, and
        // a timelapse or slow motion delivers frames at another rate than it plays
        if (recorder.isPaused) return   // no frames while paused (0.5.1)
        val spec = lastSpec
        if (spec != null && (spec.direct || (spec.captureRate > 0 && abs(spec.captureRate - spec.fps) > 0.01))) return
        val frames = recorder.framesRecorded()
        lastClipFrames = maxOf(lastClipFrames, frames)
        if (frameWatch.update(SystemClock.uptimeMillis(), frames, fps) && !warnDrop) {
            warnDrop = true
            if (Prefs.str(Prefs.DROP_ACTION) == "stop")
                autoStop("Recording stopped: frames were dropped")
            else
                record.set(true, true)
        }
    }

    /** Stop cleanly before the storage is full, rather than leave a broken clip (#28). */
    private fun guardStorage() {
        try {
            // the reserve, and room to write the proxy out after the stop (#241); honours the
            // free_bytes test hook
            val pending = recorder.pendingProxyBytes()
            if (ClipRecorder.storageFull(ClipRecorder.freeBytes(), pending)) {
                if (pending > 0) Log.i(TAG, "storage guard: ${ClipRecorder.freeBytes() / 1_000_000} MB free, " +
                        "${pending / 1_000_000} MB of proxy pieces to write out (#241)")
                autoStop("Recording stopped: the storage is full")
            }
        } catch (e: Exception) {
            Log.w(TAG, "storage check failed", e)
        }
    }

    private fun startTicker() {
        ui.removeCallbacks(ticker)
        resetFrameWatch()
        ui.post(ticker)
    }

    private fun refreshStorage(rec: Boolean) {
        if (storage.visibility != View.VISIBLE)
            return
        try {
            val dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val fs = StatFs(if (dir.exists()) dir.path else Environment.getExternalStorageDirectory().path)
            val free = fs.availableBytes
            val total = fs.totalBytes
            // the bitrates the next (or current) clip really uses, proxy included (#170); during a
            // take whether it really has a proxy (#252). Counted from what the storage guard lets a
            // take use: less the reserve and the proxy bytes still to be written (#252, #256)
            val s = lastSpec
            val usable = ClipRecorder.usableBytes(free, recorder.pendingProxyBytes())
            val proxy = if (rec) recorder.recordingWithProxy() else s?.proxy == true
            val left = if (s != null) Formats.secondsLeft(usable, s.bitrate, if (s.audio) s.audioBitrate else 0, proxy)
            else usable * 8 / 20_000_000L
            storage.set(left, if (total > 0) 1f - free / total.toFloat() else 0f, free, rec)
            if (BuildConfig.DEBUG && rec)   // the readout against the guard, for the #252 check
                Log.d(TAG, "time left ${left} s: ${free / 1_000_000} MB free, ${recorder.pendingProxyBytes() / 1000} KB of proxy to write")
        } catch (e: Exception) {
            Log.w(TAG, "storage stat failed", e)
        }
    }

    // ---- the auto values live (1.4.0, #526) ----

    private val wbSmooth = WbEstimate.Smoother()
    private var lastLive = 0L
    private var liveSig = ""

    /** The white balance the camera's auto mode uses now, kelvin (smoothed), or the manual one before it is known. */
    internal fun liveWbK(): Int = if (wbSmooth.shownK > 0) wbSmooth.shownK else Prefs.integer(Prefs.WB_K)

    /** Five times a second: the white balance estimate from the last frame's gains, and the readouts again when an auto
     *  value shown (shutter, ISO, white balance, tint) has changed. 1.3.x read them once a second. */
    private fun liveAuto() {
        val now = SystemClock.uptimeMillis()
        if (now - lastLive < 200) return
        lastLive = now
        val cc = cameraControllerOrNull() ?: return
        // a new lens, or auto white balance turned on again, starts the estimate afresh (1.4.1, #540)
        wbSmooth.track(currentLens?.let { "${it.cameraIndex}/${it.physicalId ?: ""}" }, Prefs.bool(Prefs.WB_AUTO))
        if (Prefs.bool(Prefs.WB_AUTO)) {
            val caps = currentLens?.caps
            val gains = (cc as? CameraController2)?.reelmarkWhiteBalanceGains()
            WbEstimate.estimate(gains, caps?.colorMatrix1, caps?.colorMatrix2, caps?.illuminant1 ?: 21, caps?.illuminant2 ?: 0)?.let { w ->
                if (wbSmooth.add(w) && BuildConfig.DEBUG && now - lastWbLog > 2000) {
                    lastWbLog = now
                    Log.i(TAG, String.format(Locale.US, "auto white balance (#526): %.0f K, tint %+.1f from gains %s: shown %d K, tint %+d",
                            w.kelvin, w.tint, gains?.joinToString(",") { "%.2f".format(Locale.US, it) }, wbSmooth.shownK, wbSmooth.shownTint))
                }
            }
        }
        val sig = "${if (Prefs.bool(Prefs.ISO_AUTO) && cc.captureResultHasIso()) cc.captureResultIso() else -1}|" +
                "${if (Prefs.bool(Prefs.SHUTTER_AUTO) && cc.captureResultHasExposureTime()) cc.captureResultExposureTime() else -1}|" +
                "${wbSmooth.shownK}|${wbSmooth.shownTint}"
        if (sig != liveSig && !panel.isDragging) {
            liveSig = sig
            refreshReadouts()
        }
    }

    private var lastWbLog = 0L

    private fun refreshBattery() {
        if (battery.visibility != View.VISIBLE)
            return
        val bm = getSystemService(BatteryManager::class.java)
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        // the clock and charging too, now the phone's own bars are hidden here (1.4.0, #527)
        val clock = android.text.format.DateFormat.getTimeFormat(this).format(java.util.Date())
        setTextIfChanged(battery, LayoutRules.statusLine(clock, pct, bm?.isCharging == true))   // #275
    }

    // ------------------------------------------------------------------------------------------
    // audio meters while not recording

    internal fun startAudio() {
        // no microphone in the Photo mode (#273): nothing records sound there
        if (::audio.isInitialized && photo.on) {
            audio.stop()
            return
        }
        if (!resumed || isRecording || !Prefs.bool(Prefs.SHOW_METERS) || Prefs.str(Prefs.AUDIO_SRC) == "none")
            return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            return
        // the meter listens like the recorder will: same input, same microphone (#50)
        audio.start(if (Prefs.str(Prefs.CHANNELS) == "mono") 1 else 2, Prefs.str(Prefs.METER).startsWith("vu"),
                audioSource(), Microphones.chosen(this))
    }

    /** An audio setting changed: stop the meter and start it again with the new settings, or
     *  leave it off (e.g. "No sound", meters hidden) (#50). */
    internal fun restartAudio() {
        audio.stop()
        startAudio()
    }

    // ------------------------------------------------------------------------------------------
    // engine events

    /** Times the camera was rebuilt to include the recording pipeline since the last good session. */
    private var pipelineRebuilds = 0

    /** Rebuild the camera session so it includes the recording pipeline: at most once (#33).
     *  If the rebuilt session still lacks it (some high-speed or RAW sessions can't take an extra
     *  output), fall back once to 30 fps, then give up and say so instead of looping.
     *  Returns true if a rebuild was started. */
    private fun rebuildForPipeline(): Boolean {
        if (preview.isVideoHighSpeed || pipelineRebuilds >= 1) {
            // the lens's highest normal rate below this one, not a fixed 30 (#162)
            val fps = Prefs.integer(Prefs.FPS)
            val next = LensCatalog.fallbackFps(panel.supportedFps(), fps)
            if (pipelineRebuilds < 2 && next < fps) {
                pipelineRebuilds = 2
                Prefs.put(Prefs.FPS, next)
                showToast("$fps fps can't record here: using $next fps")
                Log.i(TAG, "pipeline reopen: $fps -> $next fps fallback")
                preview.reopenCamera()
                return true
            }
            if (pipelineRebuilds < 3) {
                pipelineRebuilds = 3
                showToast("Recording isn't available with this camera setting")
                Log.i(TAG, "pipeline: giving up, recording isn't available")
            }
            return false
        }
        pipelineRebuilds++
        Log.i(TAG, "pipeline reopen: rebuild $pipelineRebuilds")
        preview.reopenCamera()
        return true
    }

    override fun onCameraSetup() {
        if (!firstFrameLogged) {
            firstFrameLogged = true
            Log.i(TAG, "camera ready " + (SystemClock.uptimeMillis() - startUptime) + " ms after onCreate")
            // a manual exposure kept from last time is said, not left to be found in dark takes (0.5.1)
            StartRules.manualNote(Prefs.bool(Prefs.ISO_AUTO), Prefs.bool(Prefs.SHUTTER_AUTO), clampIso(Prefs.integer(Prefs.ISO)),
                    shutterText(clampExposure(Prefs.lng(Prefs.EXPOSURE_NS)), Prefs.integer(Prefs.FPS), Prefs.bool(Prefs.SHUTTER_ANGLE)))?.let {
                Log.i(TAG, it)
                ui.postDelayed({ showToast(it) }, 700)
            }
            if (a11ySlateTakeForTest) {
                // test hook (#250): the slate opened, then its 'Take …, increase' node clicked as
                // TalkBack does
                a11ySlateTakeForTest = false
                ui.postDelayed({
                    onToolTapped(T_SLATE)
                    val before = Prefs.integer(Prefs.S_TAKE)
                    ui.postDelayed({
                        val clicked = slate?.clickNodeForTest("Take ", "increase")
                        Log.i(TAG, "accessibility click on the slate's node '$clicked': take $before -> ${Prefs.integer(Prefs.S_TAKE)} (#250)")
                    }, 600)
                }, 2000)
            }
            if (a11yRulerStepForTest) {
                // test hook (#242): the ISO readout's node clicked, then its ruler scrolled forward
                // one tick, as TalkBack does
                a11yRulerStepForTest = false
                ui.postDelayed({
                    val opened = readouts.accessibilityNodeProvider?.performAction(C_ISO,
                            android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK, null) == true
                    ui.postDelayed({
                        val r = panel.rulerForTest()
                        val before = r.contentDescription
                        val ok = r.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null)
                        Log.i(TAG, "accessibility: ISO readout clicked $opened; ruler '$before' scrolled forward $ok -> " +
                                "'${r.contentDescription}', ISO setting ${Prefs.integer(Prefs.ISO)} (#242)")
                    }, 800)
                }, 2000)
            }
            if (a11yClickMediaForTest) {
                // test hook (#242): the click TalkBack makes on the Media tab's node, 2 s after start
                a11yClickMediaForTest = false
                ui.postDelayed({
                    val ok = tabs.clickNodeForTest(tabBar(TAB_MEDIA, photo.on))
                    Log.i(TAG, "accessibility click on the Media tab's node: $ok, tab now $tab (#242)")
                }, 2000)
            }
            // the clip notes are parsed now, off the UI thread, not in onCreate (#124)
            Thread({ ClipNotes.preload() }, "rm-notes-load").apply {
                priority = Thread.MIN_PRIORITY
                start()
            }
        }
        recovery.setUp(SystemClock.uptimeMillis())   // the count starts again once it has run well (#208)
        // a lens tapped while this camera opened: open that one now (#197)
        if (openWaitingLens())
            return
        // and one tapped during this set-up itself (below Android 14 the engine still counts the
        // camera as opening until the set-up has returned): looked at again just after (#210)
        settleAfterSetup(0)
        if (errorLoopForTest)   // test hook (#208): fails again soon after every set-up
            ui.postDelayed({ (preview.cameraController as? CameraController2)?.onError() }, 1000)
        if (errorThenDropForTest) {
            errorThenDropForTest = false
            ui.postDelayed({ errorThenDrop() }, 1500)
        }
        // a DNG still: the engine is in photo mode for that one picture; nothing else to set up
        if (stills.wantRaw) {
            stills.onCameraSetup()
            return
        }
        // the colour pipeline and the camera-processing keys for this lens (docs/COLOUR.md, #157);
        // its capabilities are needed from here on (read by rm-caps by now, rarely here, #181)
        currentLens?.caps
        colour.refresh()
        applyRequestKeys()
        // apply the manual values the engine doesn't keep itself
        if (preview.cameraController != null) {
            if (!Prefs.bool(Prefs.WB_AUTO))
                preview.setWhiteBalanceTemperature(Prefs.integer(Prefs.WB_K))
            if (Prefs.bool(Prefs.WB_LOCK) && Prefs.bool(Prefs.WB_AUTO) && preview.supportsWhiteBalanceLock() && !preview.isWhiteBalanceLocked)
                preview.toggleWhiteBalanceLock()
        }
        // the Photo mode's still session (#273): no recording pipeline, no clip to prepare
        if (photo.on && !photo.wantsVideoSession()) {
            Prefs.edit().putInt(Prefs.ISO, clampIso(Prefs.integer(Prefs.ISO)))
                    .putLong(Prefs.EXPOSURE_NS, clampExposure(Prefs.lng(Prefs.EXPOSURE_NS))).apply()
            Log.i(TAG, "photo session: picture ${preview.currentPictureSize?.let { "${it.width}x${it.height}" }}, " +
                    "preview ${preview.currentPreviewSize?.let { "${it.width}x${it.height}" }}, RAW ${app.getRawPref() != net.sourceforge.opencamera.preview.ApplicationInterface.RawPref.RAWPREF_JPEG_ONLY}, " +
                    "drive ${photo.drive().key}")
            applyAnalysis()
            refreshAll()
            refreshShutter()
            startTestsIfDue()
            return
        }
        // The recording stream must have the preview stream's shape: the camera crops the sensor
        // per shape, so another shape would frame the clip differently from the preview.
        // The pipeline is set up in the background; if the camera session was built before it
        // existed, build it again so recording gets frames (rare: the camera takes longer).
        // Compare with THIS screen's pipeline surface: a session built with an older screen's
        // surface is no good either (#77).
        if (directTake()) {
            // a direct take brings its own surface (prepareRecorder, onDirectSurface): no pipeline
            // stream to fit, no rebuild for the pipeline (#261, #162)
            if (LensLimits.clampToLens(currentLens, panel.supportedFps())) {
                preview.reopenCamera()
                return
            }
            applyAnalysis()
            refreshAll()
            prepareRecorder()
            startTestsIfDue()
            return
        }
        if (!sessionUsesPipeline() && pipeline.isOk) {
            Log.i(TAG, "camera session built without this screen's recording pipeline; rebuilding")
            publishPipelineSurface()
            if (rebuildForPipeline())
                return
        } else if (sessionUsesPipeline()) {
            pipelineRebuilds = 0   // a good session: allow one rebuild again next time
        }
        // settings replaced as a whole (preset, Reset) or a stricter camera than the lens list
        // said: keep frame rate, ISO and shutter within this lens (#56, #80)
        // the camera is open: clamp to exactly the rates the ruler offers (#126)
        if (LensLimits.clampToLens(currentLens, panel.supportedFps())) {
            Log.i(TAG, "frame rate brought within the lens; reopening")
            preview.reopenCamera()
            return
        }
        Prefs.edit().putInt(Prefs.ISO, clampIso(Prefs.integer(Prefs.ISO)))
                .putLong(Prefs.EXPOSURE_NS, clampExposure(Prefs.lng(Prefs.EXPOSURE_NS))).apply()
        val ps = preview.currentPreviewSize
        val lens = currentLens
        if (ps != null && lens != null && fitStreamToClip(ps.width, ps.height, lens))
            return
        applyAnalysis()
        refreshAll()
        prepareRecorder()
        // a test starts only once nothing can rebuild the screen or the session under it: not
        // while this screen is rebuilt for the other bit depth (the test goes on there, #204), the
        // codec decision waits (#227) or the recording pipeline is still starting (#235)
        startTestsIfDue()
    }

    /** Starts a screenshot, self-test or record test asked for at launch (once the camera is set
     *  up and the codec decided, #227). */
    private fun startTests() {
        if (testResolution > 0) {
            val want = testResolution
            testResolution = 0
            val id = try {
                preview.getSupportedVideoQuality(Prefs.integer(Prefs.FPS).toString()).firstOrNull {
                    val p = preview.getCamcorderProfile(it)
                    minOf(p.videoFrameWidth, p.videoFrameHeight) == want
                }
            } catch (_: Exception) {
                null
            }
            Log.i(TAG, "resolution for the test: ${want}p -> ${id ?: "not offered here"}")
            if (id != null && id != Prefs.str(Prefs.QUALITY)) {
                Prefs.put(Prefs.QUALITY, id)
                preview.reopenCamera()   // the test starts after the next set-up
                return
            }
        }
        tourTag?.let {
            tourTag = null
            ui.postDelayed({ startTour(it) }, 1500)
        }
        screenshotPath?.let {
            screenshotPath = null
            // about 120 frames at 60 Hz
            ui.postDelayed({ saveScreenshot(it) { finish() } }, 2000)
        }
        selfTestPath?.let {
            selfTestPath = null
            SelfTest(this, it).start()
        }
        if (testZoomWant > 0f) {
            val all = lenses.all()
            if (testZoomLens !in all.indices || currentLens === all[testZoomLens]) {
                applyTestZoom(testZoomWant)
                testZoomWant = 0f
            }
        }
        photoTestPath?.let {
            if (!photo.on) return@let
            // the lens asked for, as in the record test (the main lens: --ez main_lens true)
            val all = lenses.all()
            if (testMainLens) {
                testMainLens = false
                testLens = all.indexOf(lenses.firstBack())
            }
            if (testLens in all.indices && currentLens !== all[testLens]) {
                val l = all[testLens]
                testLens = -1
                ui.post { selectLens(l) }   // the test runs after the next set-up
                return@let
            }
            photoTestPath = null
            // a moment for focus and exposure to settle, as a person would wait
            ui.postDelayed({ photo.runTest(it, testHoldMs) }, 1500)
        }
        recordTestPath?.let {
            val all = lenses.all()
            if (testMainLens) {   // --ez main_lens true (#240)
                testMainLens = false
                testLens = all.indexOf(lenses.firstBack())
                Log.i(TAG, "main lens for the test: index $testLens (${lenses.firstBack()?.describe()})")
            }
            if (testLens in all.indices && currentLens !== all[testLens]) {
                // posted: below Android 14 the engine counts the camera as opening until this
                // set-up has returned, and a lens chosen now would only wait (#210)
                val l = all[testLens]
                ui.post { selectLens(l) }   // camera set up again, then the test runs
                testLens = -1
                return
            }
            recordTestPath = null
            SelfTest(this, it).recordOnly()
        }
    }

    /** Makes the recording stream match the preview's shape and carry the clip's detail; true
     *  if the camera is being reopened for that. */
    private fun fitStreamToClip(pw: Int, ph: Int, lens: LensCatalog.Lens): Boolean {
        Log.i(TAG, "preview stream " + pw + "x" + ph + ", recording stream " + pipeline.inputWidth + "x" + pipeline.inputHeight)
        val pa = pw / ph.toDouble()
        val ra = pipeline.inputWidth / pipeline.inputHeight.toDouble()
        if (abs(pa - ra) > 0.02 && lens.matchStream(pa)) {
            Prefs.put(lensKey(lens), pa.toFloat())
            applyLensOutputs()
            preview.reopenCamera()
            return true
        }
        // The stream must carry the clip's own detail (#113): a 4K clip needs a stream with
        // a long side of 3840, not the 1080p-class default. Now that the clip size is known,
        // remember it for this lens and resolution and reopen once with the bigger stream.
        val spec = recordSpec()
        val need = wantedLong()   // the stream is chosen for the size wanted, then the clip fits it
        val failedHere = Prefs.sp.getBoolean(needKey(lens) + "_failed", false)
        if (!failedHere && Prefs.sp.getInt(needKey(lens), 0) != need) {
            Prefs.put(needKey(lens), need)
            val ow = pipeline.inputWidth
            val oh = pipeline.inputHeight
            applyLensOutputs()
            if (pipeline.inputWidth != ow || pipeline.inputHeight != oh) {
                Log.i(TAG, "clip " + spec.width + "x" + spec.height + " needs a larger stream: " +
                        pipeline.inputWidth + "x" + pipeline.inputHeight + "; reopening")
                preview.reopenCamera()
                return true
            }
        }
        // the clip is the full picture of its shape, never scaled up; say so when the stream can't
        // give the size wanted (the clip is then smaller, not blown up)
        val wantShort = (need * 9f / 16f).roundToInt()
        // what part of the picture the clip shows, and its scale (0.5.1: an area share read as a crop)
        Log.i(TAG, "clip ${spec.width}x${spec.height} (${if (spec.height > spec.width) "vertical" else "landscape"}, held " +
                "${if (heldUpright()) "upright" else "sideways"}): " +
                ClipShape.describe(spec.width, spec.height, pipeline.inputWidth, pipeline.inputHeight, heldUpright()) + ", not scaled up")
        if (maxOf(spec.width, spec.height) < need) {
            // said once per lens, clip size and stream (remembered), not at every start
            val k = "told_smaller_" + lens.cameraId + "_" + lens.physicalId + "_" + spec.width + "x" + spec.height
            if (toldUnfilled.add(k) && !Prefs.sp.getBoolean(k, false)) {
                Prefs.put(k, true)
                showToast("This lens gives ${spec.width}x${spec.height} here, not ${need}x$wantShort: recorded at that size, not scaled up")
            }
        }
        return false
    }

    override fun onDrawOverlay(canvas: Canvas) {
        // The engine's overlay covers the whole camera image, which the preview box crops to
        // fill its frame; draw guides against the part that is actually visible.
        val w = canvas.width
        val h = canvas.height
        val pv = preview.view
        var l = 0f
        var t = 0f
        var r = w.toFloat()
        var b = h.toFloat()
        if (pv != null && pv.width > 0) {
            l = maxOf(0, -pv.left).toFloat()
            t = maxOf(0, -pv.top).toFloat()
            r = minOf(w.toFloat(), l + previewHost.width)
            b = minOf(h.toFloat(), t + previewHost.height)
        }
        // the level is drawn against the screen as it is now (#480): its rotation, the labels' turn,
        // and the picture box's Flip and mirror, which the drawing undoes
        overlay.displayRot = display?.rotation ?: 0
        overlay.turnTarget = glyphTarget
        overlay.host180 = Math.round(((previewHost.rotation % 360f) + 360f) % 360f) == 180
        overlay.hostMirror = previewHost.scaleX < 0f
        canvas.save()
        canvas.translate(l, t)
        overlay.draw(canvas, (r - l).roundToInt(), (b - t).roundToInt(), l, t, w, h)
        canvas.restore()
    }

    // ---- the level (B12): the gravity sensor, while the camera screen is shown ----

    private val levelListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            // a little smoothing, so the line doesn't shiver: on the gravity itself, in the phone's
            // own axes, so nothing jumps when the screen or the labels turn (1.2.0, #480); the roll is
            // worked out where it is drawn, against the screen and the turn drawn then
            overlay.gravity.add(e.values[0], e.values[1], e.values[2])
        }

        override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) = Unit
    }

    /** The level's roll and tilt now, in degrees; null before the sensor has reported (B12). */
    internal fun levelNow(): Pair<Double, Double>? =
            if (overlay.levelKnown) Math.round(overlay.personRoll() * 10) / 10.0 to Math.round(overlay.tilt() * 10) / 10.0 else null

    private val startLevelLater = Runnable { if (AnalysisRules.runs(true, tab == TAB_CAMERA, resumed)) startLevel() }

    private fun startLevel() {
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return
        val s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
        // 120 times a second (0.5.0), as the person's other app reads it: the line follows the
        // hand without lag; the drawing still smooths it
        sm.registerListener(levelListener, s, LEVEL_PERIOD_US)
    }

    private fun stopLevel() {
        getSystemService(android.hardware.SensorManager::class.java)?.unregisterListener(levelListener)
        overlay.gravity.reset()
    }

    // ---- touch on the picture (B11): tap to focus, long press for AE/AF lock, both settings ----

    /** Focus and exposure held by a long press; what autofocus was before it. */
    private var aeAfLocked = false
    private var autoBeforeLock = true
    private var aeLockBeforeLock = false
    private var longPressed = false
    private var tapped = false

    private val pictureGestures by lazy {
        android.view.GestureDetector(this, object : android.view.GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapUp(e: MotionEvent): Boolean {
                tapped = true
                return false
            }

            // 0.5.1: a double tap (seen at its second touch) acts at that touch's lift
            override fun onDoubleTap(e: MotionEvent): Boolean {
                doubleTapped = true
                return false
            }
        }).apply { setIsLongpressEnabled(false) }   // the long press is timed here (Settings > Long press takes)
    }

    // the long press, timed by the setting (250-1500 ms, 0.5.0)
    private var downX = 0f
    private var downY = 0f
    private val touchSlop by lazy { android.view.ViewConfiguration.get(this).scaledTouchSlop }
    private val holdTimer = Runnable {
        longPressed = true
        onPictureHold(downX, downY)
    }

    /** The controls are hidden (a tap or long-press action, 0.5.0; the eye button, 0.5.1); the
     *  record button, the round buttons and the tabs stay, and while recording the timecode and
     *  the meters too. */
    private var cleanUi = false
    /** Hidden by the take itself ('Hide the controls while recording'), shown again at its end. */
    private var hiddenForTake = false

    /** The rotate button (0.5.1): follow the phone, upright, landscape, landscape the other way.
     *  Reelmark turns without the system's auto-rotate, and the clip follows. */
    private fun rotateNext() {
        if (isRecording) {
            showToast("Stop recording first")
            return
        }
        val next = ClipShape.nextRotate(Prefs.integer(Prefs.ROTATE_TO))
        Prefs.put(Prefs.ROTATE_TO, next)
        SettingsScreen.applyOrientationLock(this)
        showToast(when (next) {
            0 -> "Upright"
            1 -> "Landscape"
            3 -> "Landscape, the other way"
            else -> "Following how the phone is held"
        })
        clipShapeChanged()
        directTurnCheck()
        refreshButtons()
    }

    /** A prepared direct take whose orientation tag no longer fits how the phone is held is
     *  prepared again (#334: a turn to the other landscape side kept the old tag). */
    private fun directTurnCheck() {
        val s = lastSpec ?: return
        if (!directNow || !s.direct || !TakeKind.directNeedsPrepare(s.rotation, directRotation(), isRecording)) return
        Log.i(TAG, "direct take prepared again: its turn ${s.rotation} is now ${directRotation()} (#334)")
        recorder.unprepare()
        prepareRecorder()
    }

    /** The round buttons' looks: the rotate button's choice, hide or show, pause or go on. */
    internal fun refreshButtons() {
        if (!::rotateBtn.isInitialized) return
        val r = Prefs.integer(Prefs.ROTATE_TO)
        rotateBtn.set(Icons.ROTATE, r >= 0, when (r) { 0 -> "UP"; 1, 3 -> "LAND"; else -> "AUTO" },
                "Turn the screen: " + when (r) { 0 -> "upright"; 1 -> "landscape"; 3 -> "landscape the other way"; else -> "follows the phone" })
        hideBtn.set(if (cleanUi) Icons.EYE else Icons.EYE_OFF, cleanUi, null, if (cleanUi) "Show the controls" else "Hide the controls")
        val paused = ::recorder.isInitialized && recorder.isPaused
        pauseBtn.set(if (paused) Icons.RESUME else Icons.PAUSE, paused, null, if (paused) "Go on with the take" else "Pause the take")
        pauseBtn.visibility = if (isRecording && !photo.on && !lastSpecIsLapse()) View.VISIBLE else View.GONE
        rotateBtn.visibility = if (tab == TAB_CAMERA) View.VISIBLE else View.GONE
        hideBtn.visibility = if (tab == TAB_CAMERA) View.VISIBLE else View.GONE
    }

    /** A timelapse can't pause (its recorder already skips frames). */
    private fun lastSpecIsLapse() = lastSpec?.let { it.captureRate > 0 && it.captureRate < it.fps - 0.01 } == true

    private fun toggleCleanUi() {
        cleanUi = !cleanUi
        hiddenForTake = false
        if (cleanUi) panel.close()
        Log.i(TAG, "controls ${if (cleanUi) "hidden" else "shown"}")
        refreshAll()
        showToast(if (cleanUi) "Controls hidden: the same touch shows them" else "Controls shown")
    }

    /** Exposure compensation up or down by about half a stop (the tap action). */
    private fun evByHalfStop(dir: Int) {
        if (!preview.supportsExposures() || !autoExposure()) {
            showToast("Exposure compensation works with auto exposure")
            return
        }
        val step = preview.exposureStep
        val was = Prefs.integer(Prefs.EV)
        val ev = (was + dir * TouchRules.halfStopSteps(step)).coerceIn(preview.minimumExposure, preview.maximumExposure)
        Prefs.put(Prefs.EV, ev)
        preview.setExposure(ev)
        Log.i(TAG, String.format(Locale.US, "exposure step: %+.1f, now %+.1f (#461)", (ev - was) * step, ev * step))
        showToast(String.format(Locale.US, "Exposure %+.1f", ev * step))
        refreshAll()
    }

    override fun onPreviewTouch(event: MotionEvent) {
        handlePreviewTouch(event)
        // with Reelmark's zoom the engine focuses and meters where a tap lands on the zoomed picture, not where it would
        // on the whole frame (1.3.2, #507). The touch stays on the screen's coordinates, so a tap is told from a swipe as
        // when unzoomed, and only a tap's end is mapped, for the focus (1.3.3, #516: 1.3.2 moved every point of the
        // touch, so at 4x a swipe four times as long still counted as a tap)
        if (!DigitalZoom.on || event.actionMasked != MotionEvent.ACTION_UP) return
        val v = preview.view ?: return
        if (v.width <= 0 || v.height <= 0) return
        val tol = 31 * resources.displayMetrics.density + 0.5f   // the engine's swipe tolerance, on the screen
        val z = DigitalZoom.factor
        val p = DigitalZoom.tapPoint(downX, downY, event.x, event.y, v.width.toFloat(), v.height.toFloat(), z, tol)
        if (p == null) {
            Log.i(TAG, String.format(Locale.US, "touch from %.0f,%.0f to %.0f,%.0f on the picture zoomed %.1fx: a swipe, not a tap (#516)",
                    downX, downY, event.x, event.y, z))
            return
        }
        Log.i(TAG, String.format(Locale.US, "tap at %.0f,%.0f on the picture zoomed %.1fx: %.0f,%.0f of the whole frame (#507, #516)",
                event.x, event.y, z, p[0], p[1]))
        Preview.reelmark_tap_point = p
    }

    private fun handlePreviewTouch(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                longPressed = false
                tapped = false
                downX = event.x
                downY = event.y
                ui.removeCallbacks(holdTimer)
                ui.postDelayed(holdTimer, Prefs.integer(Prefs.HOLD_MS).coerceIn(150, 3000).toLong())
            }
            MotionEvent.ACTION_MOVE -> if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) ui.removeCallbacks(holdTimer)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> ui.removeCallbacks(holdTimer)
        }
        pictureGestures.onTouchEvent(event)
        // the engine's pinch is off on this lens (#498); none in slow motion, whose take isn't cropped (#508)
        if (DigitalZoom.way(canZoom(), preview.isVideoHighSpeed) == DigitalZoom.Way.CROP) digitalPinch.onTouchEvent(event)
        if (event.actionMasked != MotionEvent.ACTION_UP)
            return
        if (panel.isOpen) {   // a tap with a panel open only closes it
            panel.close()
            Preview.reelmark_touch_consumed = true
            return
        }
        if (longPressed) {   // the long press was the action; its lift focuses nothing ...
            // ... unless the long press was to focus: the engine takes the lift as its tap
            if (holdFocuses) {
                holdFocuses = false
                return
            }
            Preview.reelmark_touch_consumed = true
            return
        }
        if (doubleTapped) {
            doubleTapped = false
            if (TouchRules.doubleTap(Prefs.bool(Prefs.TOUCH_ON), TouchRules.DoubleTap.of(Prefs.str(Prefs.DOUBLE_TAP))) == TouchRules.Act.AUTOFOCUS) {
                Preview.reelmark_touch_consumed = true
                backToAutofocus()
                return
            }
        }
        if (!tapped) return   // a swipe: the engine ignores it too
        val tap = TouchRules.Tap.of(Prefs.str(Prefs.TAP_ACTION))
        // the person's top (#436), judged in the picture box: the event is in the camera view's
        // own coordinates, and that view is scaled, cropped, maybe turned or mirrored in the box (#454)
        // Flip and the mirror are the host's (#461)
        val cv = preview.view
        val host = TouchRules.Geom.of(previewHost)
        val view = if (cv != null) TouchRules.Geom.of(cv) else host.copy(left = 0f, top = 0f, rotation = 0f, scaleX = 1f)
        val upper = TouchRules.tapIsUpper(event.x, event.y, view, host, glyphTarget)
        val bp = TouchRules.boxPoint(event.x, event.y, view.w, view.h, view.left, view.top, host.rotation, host.scaleX)
        when (TouchRules.tap(Prefs.bool(Prefs.TOUCH_ON), tap, aeAfLocked, upper)) {
            TouchRules.Act.FOCUS -> {
                // the engine focuses (and meters, unless focus only) on the tapped point
                CameraController2.reelmark_tap_meters = tap == TouchRules.Tap.FOCUS_EXPOSURE
                overlay.markTap(event.x, event.y)
                Log.i(TAG, "tap on the picture: ${tap.title}")
            }
            TouchRules.Act.UNLOCK -> {
                releaseAeAf()
                Preview.reelmark_touch_consumed = true
            }
            TouchRules.Act.SHUTTER -> {
                Preview.reelmark_touch_consumed = true
                pressMain()
            }
            TouchRules.Act.HIDE_UI -> {
                Preview.reelmark_touch_consumed = true
                toggleCleanUi()
            }
            TouchRules.Act.EV_UP, TouchRules.Act.EV_DOWN -> {
                Preview.reelmark_touch_consumed = true
                Log.i(TAG, "exposure tap at ${event.x.roundToInt()},${event.y.roundToInt()} in the camera view, " +
                        "${bp[0].roundToInt()},${bp[1].roundToInt()} in the picture box (turned ${host.rotation.roundToInt()}, mirrored ${host.scaleX < 0}): " +
                        "${if (upper) "upper" else "lower"} half (#454, #461)")
                evByHalfStop(if (upper) 1 else -1)
            }
            else -> Preview.reelmark_touch_consumed = true
        }
    }

    /** The second touch of a double tap came (0.5.1). */
    private var doubleTapped = false

    /** A double tap (0.5.1): continuous autofocus again, any AE/AF lock and tapped point gone. */
    private fun backToAutofocus() {
        if (aeAfLocked) {
            aeAfLocked = false
            Prefs.edit().putBoolean(Prefs.AE_LOCK, aeLockBeforeLock).putBoolean(Prefs.AEAF_LOCKED, false).apply()
            overlay.clearLock()
        }
        Prefs.put(Prefs.FOCUS_AUTO, true)
        if (preview.cameraController != null) preview.clearFocusAreas()
        panel.applyFocus()
        applyRequestKeys()
        Log.i(TAG, "double tap: continuous autofocus")
        showToast("Auto focus")
        refreshAll()
    }

    /** The long press was 'Focus there': its lift goes on to the engine as a tap. */
    private var holdFocuses = false

    private fun onPictureHold(x: Float, y: Float) {
        val hold = TouchRules.Hold.of(Prefs.str(Prefs.HOLD_ACTION))
        Log.i(TAG, "long press on the picture: ${hold.title}")
        when (TouchRules.hold(Prefs.bool(Prefs.TOUCH_ON), hold, aeAfLocked)) {
            TouchRules.Act.LOCK -> lockAeAf(x, y)
            TouchRules.Act.UNLOCK -> releaseAeAf()
            TouchRules.Act.SHUTTER -> pressMain()
            TouchRules.Act.HIDE_UI -> toggleCleanUi()
            TouchRules.Act.RESET -> setCamMode(ControlRules.CamMode.A)
            TouchRules.Act.FOCUS -> {
                holdFocuses = true
                CameraController2.reelmark_tap_meters = false
                overlay.markTap(x, y)
            }
            else -> Unit
        }
    }

    // ---- exposure modes A / P / M and the custom slots (0.5.0, from the person's other app) ----

    /** The mode the settings amount to now, the custom slot counted only while it is unchanged. */
    internal fun camMode(): ControlRules.CamMode {
        val slot = ControlRules.CamMode.of(Prefs.str(Prefs.CAM_SLOT))?.takeIf { slotUnchanged(it) }
        return ControlRules.mode(Prefs.bool(Prefs.ISO_AUTO), Prefs.bool(Prefs.SHUTTER_AUTO), Prefs.bool(Prefs.WB_AUTO),
                Prefs.bool(Prefs.FOCUS_AUTO), Prefs.integer(Prefs.EV), slot)
    }

    private fun slotKey(m: ControlRules.CamMode) = if (m == ControlRules.CamMode.C2) Prefs.SLOT_C2 else Prefs.SLOT_C1

    private fun slotUnchanged(m: ControlRules.CamMode): Boolean {
        val saved = runCatching { JSONObject(Prefs.str(slotKey(m))) }.getOrNull() ?: return false
        val now = slotSnapshot()
        return ControlRules.slotMatches(saved, now, ControlRules.SLOT_KEYS)   // as numbers (#342)
    }

    private fun slotSnapshot() = JSONObject().apply {
        put(Prefs.ISO_AUTO, Prefs.bool(Prefs.ISO_AUTO)); put(Prefs.ISO, Prefs.integer(Prefs.ISO))
        put(Prefs.SHUTTER_AUTO, Prefs.bool(Prefs.SHUTTER_AUTO)); put(Prefs.EXPOSURE_NS, Prefs.lng(Prefs.EXPOSURE_NS))
        put(Prefs.WB_AUTO, Prefs.bool(Prefs.WB_AUTO)); put(Prefs.WB_K, Prefs.integer(Prefs.WB_K))
        put(Prefs.FOCUS_AUTO, Prefs.bool(Prefs.FOCUS_AUTO)); put(Prefs.FOCUS_DIST, Prefs.flt(Prefs.FOCUS_DIST).toDouble())
        put(Prefs.EV, Prefs.integer(Prefs.EV))
    }

    /** Keeps the current exposure, white balance and focus as custom slot [m] (C1 or C2). */
    internal fun saveSlot(m: ControlRules.CamMode) {
        Prefs.put(slotKey(m), slotSnapshot().toString())
        Prefs.put(Prefs.CAM_SLOT, m.key)
        showToast("Saved as ${m.name}")
        refreshAll()
    }

    /** A: everything automatic; P: auto exposure, the rest kept; M: manual exposure at what the
     *  camera measures now; C1/C2: the slot's values back. */
    internal fun setCamMode(m: ControlRules.CamMode) {
        val cc = preview.cameraController
        when (m) {
            ControlRules.CamMode.A -> {
                Prefs.edit().putBoolean(Prefs.ISO_AUTO, true).putBoolean(Prefs.SHUTTER_AUTO, true).putBoolean(Prefs.WB_AUTO, true)
                        .putBoolean(Prefs.FOCUS_AUTO, true).putInt(Prefs.EV, 0).putBoolean(Prefs.ISO_LOCK, false)
                        .putBoolean(Prefs.SHUTTER_LOCK, false).putString(Prefs.CAM_SLOT, "").apply()
                if (cc != null) preview.setExposure(0)
            }
            ControlRules.CamMode.P -> Prefs.edit().putBoolean(Prefs.ISO_AUTO, true).putBoolean(Prefs.SHUTTER_AUTO, true)
                    .putString(Prefs.CAM_SLOT, "").apply()
            ControlRules.CamMode.M -> {
                val e = Prefs.edit().putBoolean(Prefs.ISO_AUTO, false).putBoolean(Prefs.SHUTTER_AUTO, false).putString(Prefs.CAM_SLOT, "")
                if (cc != null && cc.captureResultHasIso()) e.putInt(Prefs.ISO, clampIso(cc.captureResultIso()))
                if (cc != null && cc.captureResultHasExposureTime()) e.putLong(Prefs.EXPOSURE_NS, clampExposure(cc.captureResultExposureTime()))
                e.apply()
            }
            ControlRules.CamMode.C1, ControlRules.CamMode.C2 -> {
                val o = runCatching { JSONObject(Prefs.str(slotKey(m))) }.getOrNull()
                if (o == null) {
                    showToast("${m.name} is empty: set the camera up, then Save as ${m.name}")
                    return
                }
                val e = Prefs.edit()
                e.putBoolean(Prefs.ISO_AUTO, o.optBoolean(Prefs.ISO_AUTO, true)).putInt(Prefs.ISO, o.optInt(Prefs.ISO, 400))
                        .putBoolean(Prefs.SHUTTER_AUTO, o.optBoolean(Prefs.SHUTTER_AUTO, true)).putLong(Prefs.EXPOSURE_NS, o.optLong(Prefs.EXPOSURE_NS, 20_833_333))
                        .putBoolean(Prefs.WB_AUTO, o.optBoolean(Prefs.WB_AUTO, true)).putInt(Prefs.WB_K, o.optInt(Prefs.WB_K, 5600))
                        .putBoolean(Prefs.FOCUS_AUTO, o.optBoolean(Prefs.FOCUS_AUTO, true)).putFloat(Prefs.FOCUS_DIST, o.optDouble(Prefs.FOCUS_DIST, 0.0).toFloat())
                        .putInt(Prefs.EV, o.optInt(Prefs.EV, 0)).putString(Prefs.CAM_SLOT, m.key).apply()
                if (cc != null) preview.setExposure(Prefs.integer(Prefs.EV))
            }
        }
        Log.i(TAG, "exposure mode ${m.name}")
        panel.applyExposureMode()
        panel.applyWb()
        panel.applyFocus()
        showToast(m.title)
        refreshAll()
    }

    /** AE/AF lock: the distance autofocus found is held (manual focus at it) and auto exposure
     *  is locked where the lens can; "AE/AF lock" shows on the picture until released. */
    /** AE/AF lock on the picture's middle (holding the shutter, 1.3.1, #496). */
    internal fun lockAeAfMiddle() = lockAeAf(previewHost.width / 2f, previewHost.height / 2f)

    private fun lockAeAf(x: Float, y: Float) {
        val cc = preview.cameraController ?: return
        previewHost.performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        autoBeforeLock = Prefs.bool(Prefs.FOCUS_AUTO)
        aeLockBeforeLock = Prefs.bool(Prefs.AE_LOCK)
        if (autoBeforeLock && cc.captureResultHasFocusDistance())
            Prefs.put(Prefs.FOCUS_DIST, cc.captureResultFocusDistance())
        Prefs.put(Prefs.FOCUS_AUTO, false)
        panel.applyFocus()
        val canAe = currentLens?.caps?.aeLock == true
        if (canAe) Prefs.put(Prefs.AE_LOCK, true)
        applyRequestKeys()
        aeAfLocked = true
        // remembered as a lock, so the next start undoes it (StartRules, 0.5.1)
        Prefs.edit().putBoolean(Prefs.AEAF_LOCKED, true).putBoolean(Prefs.AEAF_BEFORE_FOCUS, autoBeforeLock).apply()
        overlay.setLock(x, y, if (canAe) "AE/AF lock" else "AF lock")
        Log.i(TAG, "AE/AF lock on (AE lock ${if (canAe) "on" else "not offered by this lens"})")
        refreshAll()
    }

    private fun releaseAeAf() {
        if (!aeAfLocked) return
        aeAfLocked = false
        Prefs.edit().putBoolean(Prefs.FOCUS_AUTO, autoBeforeLock).putBoolean(Prefs.AE_LOCK, aeLockBeforeLock)
                .putBoolean(Prefs.AEAF_LOCKED, false).apply()
        panel.applyFocus()
        applyRequestKeys()
        overlay.clearLock()
        Log.i(TAG, "AE/AF lock released")
        showToast("AE/AF lock released")
        refreshAll()
    }

    /** Where the person is, for the orientation asked for (1.3.0, #503). */
    internal fun orientationPlace(): SettingsScreen.Companion.Place = when {
        tab == TAB_CAMERA -> SettingsScreen.Companion.Place.CAMERA
        media?.viewerOpen() == true && tab == TAB_MEDIA -> SettingsScreen.Companion.Place.VIEWER
        else -> SettingsScreen.Companion.Place.OTHER_TAB
    }

    /** Debug: the zoom a test asked for (0: none) and for which lens (-1: the one open). */
    private var testZoomWant = 0f
    private var testZoomLens = -1

    private fun applyTestZoom(want: Float) {
        if (!canZoom()) {
            Log.i(TAG, "zoom test: ${currentLens?.describe()} can't zoom itself: Reelmark's zoom (#498)")
            setDigitalZoom(want)
            panel.refresh()
            showZoomValue(DigitalZoom.factor)   // shown as a pinch shows it (1.4.3, #555)
        } else {
            val z = (0..preview.maxZoom).minByOrNull { kotlin.math.abs(preview.getZoomRatio(it) - want) } ?: 0
            Prefs.put(Prefs.ZOOM, z)
            preview.zoomTo(z, false, false)
            Log.i(TAG, String.format(Locale.US, "zoom test: ${currentLens?.describe()} to %.2fx of %.2fx at most (#498)",
                    preview.getZoomRatio(z), preview.getZoomRatio(preview.maxZoom)))
            showZoomValue(preview.getZoomRatio(z))
        }
    }

    /** The lens can zoom: the engine's zoom and a top ratio above 1x (1.3.0, #498: the emulator's back lens lists
     *  1.0x to 1.0x, which showed a ruler of one step that did nothing). */
    internal fun canZoom(): Boolean = ::preview.isInitialized && preview.supportsZoom() &&
            ControlRules.zoomUseful(preview.getZoomRatio(0), preview.getZoomRatio(preview.maxZoom))

    override fun onZoomGesture(zoom: Int) {
        Prefs.put(Prefs.ZOOM, zoom)
        panel.refresh()
        // the ratio while pinching (1.3.0, #498)
        showZoomValue(preview.getZoomRatio(zoom))
    }

    // ------------------------------------------------------------------------------------------
    // messages

    /** The zoom while it changes, over the picture's middle on a dark pill (1.4.3, #555: as a message it lay over the
     *  readouts at the top). */
    internal fun showZoomValue(ratio: Float) {
        // a HUD view at the screen's own scale (1.4.4, #563: drawn into the picture's overlay it came out small)
        zoomPill.set(String.format(Locale.US, "%.1fx", ratio))
        zoomPill.animate().cancel()   // a fade still running would hide it again (1.4.5, #579)
        zoomPill.alpha = 1f
        Log.i(TAG, String.format(Locale.US, "zoom %.1fx shown over the picture (#555, #563)", ratio))
        ui.removeCallbacks(zoomGone)
        ui.postDelayed(zoomGone, testZoomShowMs)
    }

    private val zoomGone = Runnable { zoomPill.animate().alpha(0f).setDuration(200).start() }

    /** How long the zoom stays shown (debug, --el zoom_show_ms: long enough for a screenshot of the zoom_to test). */
    private var testZoomShowMs = 900L

    private val hideToast = Runnable {
        toast.visibility = View.GONE
        readouts.alpha = 1f
    }

    /** The message [msg] goes at once if it is the one showing (1.4.2, #548: the stabiliser popover's message outlived it). */
    internal fun hideToastIf(msg: String) {
        if (toast.visibility == View.VISIBLE && toast.text?.toString() == msg) {
            ui.removeCallbacks(hideToast)
            hideToast.run()
            root.requestLayout()
        }
    }

    /** The message lies over the top strip's readouts (a panel open in the strip layout): they fade under it
     *  while it shows, so no words lie over words (1.3.0, #504). */
    private var toastOverReadouts = false
        set(v) {
            field = v
            readouts.alpha = if (v && toast.visibility == View.VISIBLE) 0.15f else 1f
        }

    internal fun showToast(msg: String) {
        toast.text = msg
        toast.visibility = View.VISIBLE
        toast.bringToFront()
        ui.removeCallbacks(hideToast)
        ui.postDelayed(hideToast, 2200)
        root.requestLayout()
    }

    // ------------------------------------------------------------------------------------------
    // --screenshot equivalent: "adb shell am start -n app.reelmark.camera/.CineActivity --es screenshot <name.png>"

    private fun saveScreenshot(name: String, then: (() -> Unit)?) {
        val decor = window.decorView
        val bm = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
        PixelCopy.request(window, bm, {
            val out = outFile(name)
            try {
                FileOutputStream(out).use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
                Log.i(TAG, "screenshot saved $out")
            } catch (e: Exception) {
                Log.e(TAG, "screenshot failed", e)
            }
            then?.invoke()
        }, ui)
    }

    // ---- the screen tour (debug test hook, 0.5.1): every screen and main panel in turn, a
    // screenshot of each into the app's files folder (phone-test pulls them into its archive) ----

    /** The tour's name prefix (letters, digits, dot, dash, underscore), or null for none. */
    private var tourTag: String? = null

    /** Debug (1.2.1, #481): each readout's panel and each tool panel opened in turn, a screenshot
     *  of each saved as <tag>_NN_<name>.png in the app's files. */
    /** Debug (1.3.0, #497): the tools panel's chips tapped in turn, with a screenshot and the panel's state
     *  logged after each. */
    private fun startToolTaps(taps: List<Int>) {
        panel.close()
        panel.toggleTool(T_TOOLS)
        fun step(i: Int) {
            if (i >= taps.size) {
                Log.i(TAG, "tool taps done (#497)")
                return
            }
            panel.tapChipForTest(taps[i])
            Log.i(TAG, "tool tap ${taps[i]} (#497): ${panel.toolsStateForTest()}")
            ui.postDelayed({ saveScreenshot("tools_%02d.png".format(Locale.US, i + 1)) { ui.post { step(i + 1) } } }, 700)
        }
        step(0)
    }

    /** Debug: the message the panel tour shows at each panel (null: none). */
    private var panelTourToast: String? = null

    private fun startPanelTour(tag: String) {
        val steps = ArrayList<Pair<String, () -> Unit>>()
        for ((i, n) in listOf("lens", "fps", "shutter", "iris", "iso", "wb", "tint").withIndex())
            steps += n to { panel.close(); panel.toggleCell(i) }
        for ((t, n) in listOf(T_EV to "ev", T_FOCUS to "focus", T_TOOLS to "tools", T_LUT to "lut", T_STAB to "stab", T_ZOOM to "zoom"))
            steps += n to { panel.close(); panel.toggleTool(t) }
        fun step(i: Int) {
            if (i >= steps.size) {
                panel.close()
                Log.i(TAG, "panel tour '$tag' done: ${steps.size} panels")
                return
            }
            val (name, act) = steps[i]
            try {
                act()
            } catch (e: RuntimeException) {
                Log.w(TAG, "panel tour step $name failed", e)
            }
            panelTourToast?.let { msg -> ui.postDelayed({ showToast(msg) }, 300) }
            ui.postDelayed({ saveScreenshot("${tag}_%02d_$name.png".format(Locale.US, i + 1)) { ui.post { step(i + 1) } } }, 900)
        }
        Log.i(TAG, "panel tour '$tag': ${steps.size} panels")
        step(0)
    }

    private fun startTour(tag: String) {
        val wasPhoto = photo.on
        val steps = ArrayList<Pair<String, () -> Unit>>()
        steps += "video" to { if (photo.on) setMode(ModeSettings.Mode.VIDEO) }
        steps += "video-fps" to { panel.toggleCell(C_FPS) }
        steps += "video-exposure" to { panel.close(); panel.toggleTool(T_EV) }
        steps += "video-tools" to { panel.close(); panel.toggleTool(T_TOOLS) }
        steps += "video-lut" to { panel.close(); panel.toggleTool(T_LUT) }
        steps += "video-recording" to { panel.close(); toggleRecording() }
        // 0.5.3 (#339): during the take, the controls shown and the ISO panel open: the pause
        // button stays clear of it sideways
        steps += "video-recording-panel" to { if (cleanUi) toggleCleanUi(); panel.toggleCell(C_ISO) }
        steps += "video-stopped" to { panel.close(); if (isRecording) toggleRecording() }
        steps += "slate" to { onToolTapped(T_SLATE) }
        steps += "media" to { slate?.hide(); showTab(TAB_MEDIA) }
        steps += "settings-video" to { showTab(TAB_SETTINGS); settings?.panelShown = SettingsScreen.Panel.VIDEO }
        steps += "settings-photo" to { settings?.panelShown = SettingsScreen.Panel.PHOTO }
        steps += "settings-shared" to { settings?.panelShown = SettingsScreen.Panel.SHARED }
        steps += "photo" to { showTab(TAB_CAMERA); setMode(ModeSettings.Mode.PHOTO) }
        steps += "photo-drive" to { panel.toggleTool(T_DRIVE) }
        steps += "photo-format" to { panel.close(); panel.toggleTool(T_FORMAT) }
        steps += "photo-timer" to { panel.close(); panel.toggleTool(T_TIMER) }
        steps += "photo-hidden" to { panel.close(); toggleCleanUi() }
        fun step(i: Int) {
            if (i >= steps.size) {
                if (cleanUi) toggleCleanUi()
                setMode(if (wasPhoto) ModeSettings.Mode.PHOTO else ModeSettings.Mode.VIDEO)
                Log.i(TAG, "screen tour '$tag' done: ${steps.size} screens")
                return
            }
            val (name, act) = steps[i]
            try {
                act()
            } catch (e: RuntimeException) {
                Log.w(TAG, "screen tour step $name failed", e)
            }
            // a mode switch reopens the camera: a longer wait
            val wait = if (name == "photo" || name == "video" || name == "video-recording") 2500L else 1200L
            ui.postDelayed({
                saveScreenshot("${tag}_%02d_$name.png".format(Locale.US, i + 1)) { ui.post { step(i + 1) } }
            }, wait)
        }
        Log.i(TAG, "screen tour '$tag': ${steps.size} screens")
        step(0)
    }

    internal fun outFile(name: String): File {
        val f = File(name)
        return if (f.isAbsolute) f else File(getExternalFilesDir(null) ?: filesDir, name)
    }

    // ------------------------------------------------------------------------------------------
    /** Lays out every part of the camera screen for portrait or landscape. */
    private inner class Root(c: Context) : ViewGroup(c) {
        private val flashPaint = Theme.stroke(Theme.REC, 10f)
        private var flashUntil = 0L

        init {
            setWillNotDraw(false)
        }

        fun flash() {
            flashUntil = SystemClock.uptimeMillis() + 300
            invalidate()
            postDelayed({ invalidate() }, 320)
        }

        override fun onApplyWindowInsets(wi: WindowInsets): WindowInsets {
            // 1.4.0 (#528, #529, #530): one even safe area: the bars while they show (none on the camera screen), the
            // display cutout and the rounded corners, made symmetric (LayoutRules.safeMargins). 1.3.x took the bars' and
            // cutout's insets side by side: 75 px under the left column for the gesture bar against 10 px above it, the
            // panel 132 px from the cutout's edge and 12 px from the other, where the rounded corners cut it
            val bars = wi.getInsets(WindowInsets.Type.systemBars())
            val cut = wi.getInsets(WindowInsets.Type.displayCutout())
            val radii = FloatArray(4)
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                val pos = intArrayOf(android.view.RoundedCorner.POSITION_TOP_LEFT, android.view.RoundedCorner.POSITION_TOP_RIGHT,
                        android.view.RoundedCorner.POSITION_BOTTOM_RIGHT, android.view.RoundedCorner.POSITION_BOTTOM_LEFT)
                for (i in 0 until 4) radii[i] = (wi.getRoundedCorner(pos[i])?.radius ?: 0).toFloat()
            }
            if (testCornerPx > 0) for (i in 0 until 4) radii[i] = maxOf(radii[i], testCornerPx.toFloat())   // debug (test_corner_px)
            val m = LayoutRules.safeMargins(floatArrayOf(maxOf(bars.left, cut.left).toFloat(), maxOf(bars.top, cut.top).toFloat(),
                    maxOf(bars.right, cut.right).toFloat(), maxOf(bars.bottom, cut.bottom).toFloat()), radii, Theme.dp(LayoutRules.BASE_MARGIN_DP))
            val now = Insets.of(m[0].roundToInt(), m[1].roundToInt(), m[2].roundToInt(), m[3].roundToInt())
            if (now != barInsets && BuildConfig.DEBUG)
                Log.i(TAG, "safe area (#528): bars $bars, cutout $cut, corners ${radii.joinToString(",") { it.roundToInt().toString() }} px: margins $now")
            barInsets = now
            requestLayout()
            return wi
        }

        override fun onMeasure(wSpec: Int, hSpec: Int) {
            val w = MeasureSpec.getSize(wSpec)
            val h = MeasureSpec.getSize(hSpec)
            setMeasuredDimension(w, h)
            layoutChildren(w, h, true)
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) = layoutChildren(r - l, b - t, false)

        /** Left-handed (B13): sideways, everything is laid out mirrored, the controls on the left. */
        private var mirrorW = 0f

        /** The turn the controls are placed with (1.2.2, the person's frame: -90, 0, 90 or 180), the
         *  screen's size, and the width of the frame laid out in. */
        private var turnNow = 0
        private var scrW = 0f
        private var scrH = 0f
        private var perW = 0f

        private fun place(v: View, l0: Float, t: Float, r0: Float, b: Float, measure: Boolean) {
            val l = if (mirrorW > 0) mirrorW - r0 else l0
            val r = if (mirrorW > 0) mirrorW - l0 else r0
            if (v === previewHost) picPerson = floatArrayOf(l, t, r, b)
            put(v, l, t, r, b, measure)
        }

        /** The picture's box in the person's frame as laid out now, for the zoom pill (1.4.4, #563). */
        private var picPerson: FloatArray? = null

        /** The zoom pill over the picture's middle, a little above it, at its own size, turned with the controls. */
        private fun placeZoomPill(m: Boolean) {
            val pic = picPerson ?: return
            val c = LayoutRules.zoomPillCentre(pic)
            val s = zoomPill.size()
            put(zoomPill, c[0] - s[0] / 2, c[1] - s[1] / 2, c[0] + s[0] / 2, c[1] + s[1] / 2, m)
        }

        /** Lays [v] out at [l]..[r] x [t]..[b] of the person's frame (1.2.2): a control at its own size
         *  there, turned onto the screen as a whole by the controls' turn; the picture is placed on the
         *  screen unturned (the camera's picture turns with the phone by itself, and its own rotation is
         *  Flip's). Unturned, as before. */
        private fun put(v: View, l: Float, t: Float, r: Float, b: Float, measure: Boolean) {
            val turned = v !== previewHost && turnNow != 0
            val a = ControlRules.toScreen(l, t, turnNow, scrW, scrH)
            val c = ControlRules.toScreen(r, b, turnNow, scrW, scrH)
            val w = if (turned) r - l else abs(c[0] - a[0])
            val h = if (turned) b - t else abs(c[1] - a[1])
            val pl = ((a[0] + c[0]) / 2 - w / 2).roundToInt()
            val pt = ((a[1] + c[1]) / 2 - h / 2).roundToInt()
            val pw = maxOf(0, w.roundToInt())
            val ph = maxOf(0, h.roundToInt())
            if (measure) {
                v.measure(MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY))
            } else {
                v.layout(pl, pt, pl + pw, pt + ph)
                if (v !== previewHost && v.rotation != turnNow.toFloat()) v.rotation = turnNow.toFloat()
            }
        }

        /** How many lines a message may take where it is placed (1.2.2, #486): changed only when it
         *  differs, as each change asks for a layout again. One line is a single-line text cut short at
         *  its end with an ellipsis. */
        private var toastLineMax = 0

        private fun toastLines(n: Int) {
            if (n == toastLineMax) return
            toastLineMax = n
            toast.isSingleLine = n == 1
            if (n > 1) toast.maxLines = n
            toast.ellipsize = android.text.TextUtils.TruncateAt.END
        }

        /** The message's style (1.3.0, #501): slim (12 sp, 4 dp padding) in a low band beside the picture, else the
         *  usual one; changed only when it differs. */
        private var toastSlimNow = false

        private fun toastSlim(slim: Boolean) {
            if (slim == toastSlimNow) return
            toastSlimNow = slim
            toast.textSize = if (slim) 12f else 14f
            val v = Theme.dpi(if (slim) 4f else 8f)
            toast.setPadding(Theme.dpi(14f), v, Theme.dpi(14f), v)
        }

        private fun placeWrap(v: View, cx0: Float, top: Float, measure: Boolean) {
            val cx = if (mirrorW > 0) mirrorW - cx0 else cx0
            if (measure) {
                if (v === toast) {
                    toastSlim(false)
                    toastLines(6)
                }
                v.measure(MeasureSpec.makeMeasureSpec(if (perW > 0) perW.roundToInt() else 4000, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            } else {
                val w = v.measuredWidth
                val h = v.measuredHeight
                put(v, cx - w / 2f, top, cx + w / 2f, top + h, false)
            }
        }

        /** A message centred at [cx0] from [top], at most [maxW] wide (its lines wrap) and [lines] lines
         *  (0: up to six): sideways in the left column or the top strip (1.2.1, #485; 1.2.2, #486). */
        private fun placeWrapIn(v: View, cx0: Float, top: Float, maxW: Float, measure: Boolean, lines: Int = 0) {
            val cx = if (mirrorW > 0) mirrorW - cx0 else cx0
            if (measure) {
                if (v === toast) toastLines(if (lines > 0) lines else 6)
                v.measure(MeasureSpec.makeMeasureSpec(maxOf(1, maxW.roundToInt()), MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            } else {
                val w = v.measuredWidth
                val h = v.measuredHeight
                if (BuildConfig.DEBUG && v === toast && toast.visibility == View.VISIBLE)
                    Log.i(TAG, "toast placed (#486): ${w}x$h at most ${maxW.roundToInt()} wide, $lines lines, single ${toast.isSingleLine}, '${toast.text}'")
                put(v, cx - w / 2f, top, cx + w / 2f, top + h, false)
            }
        }

        /** Upright with an upright picture (a 9:16 clip, a photo held upright; 1.2.2, #492, #493): as
         *  sideways (#479), nothing lies on the picture in fit and bars. ControlRules.uprightLayout's top
         *  bar (the storage chip, the timecode, the rotate and hide buttons) and the readouts above it on
         *  a graphite backing, the tools and the record row below it, the picture the largest box
         *  between them, centred; an open panel takes its room above the tools from the picture. Fill:
         *  the picture takes the whole area and the rows lie over it on dark translucent backings. */
        private fun layoutUprightVertical(left: Float, top: Float, right: Float, contentBottom: Float, d: Float, m: Boolean) {
            val layoutMode = ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT))
            val fill = layoutMode == ControlRules.PreviewLayout.FILL
            // an open panel no longer moves the picture (1.4.0, #535): it is a popover over its edge
            val u = ControlRules.uprightLayout(layoutMode, left, top, right, contentBottom, 1f / frameRatio(), false, d)
            val p = u.pic
            place(previewHost, p[0], p[1], p[2], p[3], m)
            this@CineActivity.overlay.surroundRatio = if (fill) 1f / frameRatio() else 0f
            // the backings: graphite outside the picture, translucent where the rows lie over it (fill)
            val backC = if (fill || turnedNow()) Theme.EDGE_SCRIM else Theme.PANEL
            infoBack.set(backC, 0f)
            infoBack2.set(backC, 0f)
            place(ctrlBack, 0f, 0f, 0f, 0f, m)
            // the controls hidden: the backing behind the timecode's bar only, not the readouts' empty row
            place(infoBack, left, u.top[1], right, if (cleanUi && !panel.isOpen) u.top[3] else u.read[3], m)
            place(infoBack2, left, u.tools[1], right, u.row[3], m)
            // the top bar: the storage chip (and the battery) at the left, the round buttons at the right,
            // the timecode between them
            val bs = 40 * d
            val by = (u.top[1] + u.top[3]) / 2
            // a narrow bar keeps the timecode readable (1.4.4, #568): smaller buttons, a short chip
            val tb = ControlRules.topRow(right - left, d)
            val tbs = tb.button
            place(hideBtn, right - tb.edge - tbs, by - tbs / 2, right - tb.edge, by + tbs / 2, m)
            place(rotateBtn, right - tb.edge - tb.gap - 2 * tbs, by - tbs / 2, right - tb.edge - tb.gap - tbs, by + tbs / 2, m)
            val chipW = tb.chip
            storage.setNarrow(tb.narrow)
            place(storage, left + tb.edge, by - 13 * d, left + tb.edge + chipW, by + 13 * d, m)
            val tl = left + tb.edge + tb.gap + chipW
            // the clock and battery pill over the picture's top edge, sized to its words (1.4.1, #538: in the top bar it had
            // a fixed 64 dp box and lost the battery); in fill under the readouts
            placePill((p[0] + p[2]) / 2, maxOf(p[1], u.read[3]) + 6 * d, LayoutRules.uprightPillRoom(p[0], p[2], d), m)   // within the picture (#569, #581)
            place(timecode, tl, u.top[1] + 4 * d, right - tb.edge - 2 * tb.gap - 2 * tbs, u.top[3] - 4 * d, m)
            place(resBadge, 0f, 0f, 0f, 0f, m)
            place(readouts, left + 4 * d, u.read[1], right - 4 * d, u.read[3], m)
            place(readoutsRight, 0f, 0f, 0f, 0f, m)
            place(tools, left + 8 * d, u.tools[1], right - 8 * d, u.tools[3], m)
            val row = u.row
            val rowH = row[3] - row[1]
            val cx = (left + right) / 2
            val sideW = (right - left) * 0.27f
            place(histogram, left + 8 * d, row[1] + 10 * d, left + 8 * d + sideW, row[3] - 10 * d, m)
            place(meters, right - 8 * d - sideW, row[1] + 10 * d, right - 8 * d, row[3] - 10 * d, m)
            val rb = 70 * d
            place(record, cx - rb / 2, row[1] + (rowH - rb) / 2, cx + rb / 2, row[1] + (rowH + rb) / 2, m)
            place(pauseBtn, cx - rb / 2 - 16 * d - bs, row[1] + (rowH - bs) / 2, cx - rb / 2 - 16 * d, row[1] + (rowH + bs) / 2, m)
            // the open panel: a popover under the readout or over the tool that opened it (1.4.0, #535)
            val readR = floatArrayOf(left + 4 * d, u.read[1], right - 4 * d, u.read[3])
            val toolR = floatArrayOf(left + 8 * d, u.tools[1], right - 8 * d, u.tools[3])
            placePopover(panelOpener(readR, toolR), toolR, if (panel.openCell() >= 0) LayoutRules.Side.BELOW else LayoutRules.Side.ABOVE,
                    floatArrayOf(left, top, right, contentBottom), false, d, m)
            // over the readouts for its moment, never on the picture (#492)
            placeWrap(toast, cx, u.read[1] + 4 * d, m)
        }

        private fun layoutChildren(sw: Int, sh: Int, m: Boolean) {
            layingOut = true
            try {
                layoutAll(sw, sh, m)
            } finally {
                layingOut = false
            }
        }

        /** The pill's own text size (12 sp) and a paint to measure its words at it (1.4.2, #549). */
        // in dp, not sp (1.4.4, #569: at font scale 2.0 the pill grew wider than the picture); it is fitted to the picture
        private val pillBasePx = LayoutRules.pillTextPx(resources.displayMetrics.density, resources.configuration.fontScale)
        private val pillPaint = android.text.TextPaint()

        /** Sideways with a left column: the room over it, from the safe edge to just short of the picture (1.4.4, #561). */
        private var colRoom: FloatArray? = null

        /** Sideways: the picture and the free bands beside it, for the popovers (1.4.3, #553); null / empty upright. */
        private var bandPic: FloatArray? = null
        private var bands: List<FloatArray> = emptyList()

        /** Where the clock and battery pill is in the person's frame (null: not shown), for the popovers to keep clear of. */
        private var pillRect: FloatArray? = null

        /** The clock and battery pill centred on [cx] from [top], sized to its words within [room] (1.4.1, #538): on one line
         *  when it fits, else the battery under the clock (LayoutRules.pillFit). */
        private fun placePill(cx: Float, top: Float, room: Float, m: Boolean) {
            val s = pillSize(room)
            if (s == null) {
                pillRect = null
                place(battery, 0f, 0f, 0f, 0f, m)
                return
            }
            val r = floatArrayOf(cx - s[0] / 2, top, cx + s[0] / 2, top + s[1])
            pillRect = r
            place(battery, r[0], r[1], r[2], r[3], m)
        }

        /** The pill's width and height within [room] (null: not shown), its words' size set after this pass. */
        private fun pillSize(room: Float): FloatArray? {
            if (battery.visibility != View.VISIBLE || room <= 0f) return null
            val t = battery.text.toString()
            val parts = t.split("  ", limit = 2)
            // measured at the pill's own size, then made smaller where the room needs it (1.4.2, #549)
            pillPaint.set(battery.paint)
            pillPaint.textSize = pillBasePx
            val pad = (battery.paddingLeft + battery.paddingRight).toFloat() + 2f
            val (w, lines, scale) = LayoutRules.pillFit(pillPaint.measureText(t), pillPaint.measureText(parts[0]),
                    pillPaint.measureText(parts.getOrElse(1) { "" }), pad, room)
            val want = pillBasePx * scale
            // set after this pass, never inside it (a new text size asks for a layout)
            if (kotlin.math.abs(battery.textSize - want) > 0.5f) ui.post { battery.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, want) }
            val h = (pillPaint.fontSpacing * scale) * lines + battery.paddingTop + battery.paddingBottom.toFloat()
            return floatArrayOf(w, h)
        }

        private fun layoutAll(sw: Int, sh: Int, m: Boolean) {
            bandPic = null   // set again by the sideways layout (1.4.3, #553)
            bands = emptyList()
            colRoom = null   // (1.4.4, #561)
            storage.setNarrow(false)   // set again by a narrow upright top bar only (1.4.9, #600: it stuck after turning)
            place(tabBack, 0f, 0f, 0f, 0f, m)   // only sideways (#566)
            // the person's frame (1.2.2): with the controls turned a quarter the screen is laid out for
            // the other shape, and each view turned onto the screen as it is placed (put)
            turnNow = Math.round(glyphTarget)
            scrW = sw.toFloat()
            scrH = sh.toFloat()
            val quarter = turnNow % 180 != 0
            val fw = if (quarter) sh else sw
            val fh = if (quarter) sw else sh
            perW = fw.toFloat()
            val ins = ControlRules.personInsets(barInsets.left.toFloat(), barInsets.top.toFloat(), barInsets.right.toFloat(),
                    barInsets.bottom.toFloat(), turnNow)
            mirrorW = if (layLand && Prefs.bool(Prefs.LEFT_HANDED)) fw.toFloat() else 0f
            val d = Theme.dp(1f)
            val w = fw.toFloat()
            val h = fh.toFloat()
            // left-handed, the layout is worked out unmirrored and then flipped: the insets swap
            // sides, so the tabs and the rail never sit under a cutout or the navigation bar (#345)
            val (insetL, insetR) = ControlRules.layoutInsets(ins[0].roundToInt(), ins[2].roundToInt(), mirrorW > 0)
            val left = insetL.toFloat()
            val top = ins[1]
            val right = w - insetR
            val bottom = h - ins[3]
            if (!layLand) {
                readouts.setColumns(0)
                val tabH = LayoutRules.UP_TABS_DP * d
                // above the navigation bar, now that it stays shown (0.5.1): the gesture handle
                // would otherwise lie over the tabs' labels
                place(tabs, 0f, bottom - tabH, w, bottom, m)
                place(tabInset, 0f, 0f, 0f, 0f, m)
                val contentBottom = bottom - tabH
                // screens on top of the camera layout
                for (v in screens())
                    place(v, 0f, top, w, contentBottom, m)

                // the rows' sizes from LayoutRules, which also keeps the picture there while the controls turn (1.4.1, #545)
                var y = top
                val tcH = LayoutRules.UP_TC_DP * d
                y += tcH
                val statusH = LayoutRules.UP_STATUS_DP * d
                val readH = LayoutRules.UP_READ_ROW_DP * d
                val toolH = LayoutRules.UP_TOOL_ROW_DP * d
                val panelH = LayoutRules.UP_PANEL_ROOM_DP * d
                val storH = LayoutRules.UP_STORAGE_DP * d
                val avail = contentBottom - y - (statusH + readH + toolH + panelH + 12 * d)
                if (frameVertical()) {
                    layoutUprightVertical(left, top, right, contentBottom, d, m)
                    placeZoomPill(m)   // (1.4.4, #563: this branch returns before the end of the layout)
                    onboarding?.let { place(it.view(), 0f, 0f, w, h, m) }
                    return
                }
                // the backings are for the column, the strips and the upright picture's rows (#479, #492)
                place(infoBack, 0f, 0f, 0f, 0f, m)
                place(infoBack2, 0f, 0f, 0f, 0f, m)
                place(ctrlBack, 0f, 0f, 0f, 0f, m)
                // clear of the round buttons at the row's right (and as far in at its left, so it
                // stays centred): they covered its last digits (1.1.1, the #387 sheets at 1080x2340).
                // Placed here, after the vertical clip's own layout has returned: placed before it
                // too, the timecode and battery moved and moved back in every pass, and each move
                // was an accessibility change (#275)
                // (1.4.5, #583: the narrow rule here too; 1.4.6, #589: the timecode after the storage chip when it shows; the
                // bar's rects from LayoutRules.uprightLandscapeTop)
                val tb = ControlRules.topRow(right - left, d)
                val card = LayoutRules.uprightLandscapeRows(top, contentBottom, left, right, frameRatio(), panel.isOpen, d).getOrElse(5) { 1f } > 0f
                val bar = LayoutRules.uprightLandscapeTop(left, right, top, !card, d)
                place(timecode, bar.timecode[0], bar.timecode[1], bar.timecode[2], bar.timecode[3], m)
                // the clock and battery pill under the timecode, centred, clear of its digits (1.4.0, #527)
                placePill((left + right) / 2, top + tcH + 2 * d, right - left - 32 * d, m)
                // the preview layout (#300, #387): full screen fills the whole area behind the controls
                // with what lies outside the frame dimmed; the other two keep the picture in its own
                // row, nothing over it
                val layoutMode = ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT))
                val barsUpright = layoutMode == ControlRules.PreviewLayout.BARS
                // the panel's room only while it is open, and what height is left spread over three gaps
                // instead of one blank band under the tools (#412)
                // the rows stay where they are whether a panel is open or not (#432); the spare height
                // in at most 48 dp gaps, the rest centring the block on a tall screen (#425)
                val rows = LayoutRules.uprightLandscapeRows(top, contentBottom, left, right, frameRatio(), panel.isOpen, d)
                val pvH = rows[1]
                run {
                    y = rows[0]
                    val box = ControlRules.previewBox(layoutMode, left, if (layoutMode == ControlRules.PreviewLayout.FILL) top else y,
                            right, if (layoutMode == ControlRules.PreviewLayout.FILL) contentBottom else y + pvH, frameRatio(), y, y + pvH, topAligned = true)
                    place(previewHost, box[0], box[1], box[2], box[3], m)
                    this@CineActivity.overlay.surroundRatio = if (layoutMode == ControlRules.PreviewLayout.FILL) frameRatio() else 0f
                    y = rows[2]
                }
                val sideW = (right - left) * 0.27f
                place(histogram, left + 8 * d, y + 10 * d, left + 8 * d + sideW, y + statusH - 10 * d, m)
                place(meters, right - 8 * d - sideW, y + 10 * d, right - 8 * d, y + statusH - 10 * d, m)
                val rb = 70 * d
                place(record, (left + right) / 2 - rb / 2, y + (statusH - rb) / 2, (left + right) / 2 + rb / 2, y + (statusH + rb) / 2, m)
                // 0.5.1: rotate and hide at the right of the timecode row, pause beside record
                val bs = 40 * d
                val tbs = tb.button
                place(rotateBtn, bar.rotate[0], bar.rotate[1], bar.rotate[2], bar.rotate[3], m)
                place(hideBtn, bar.hide[0], bar.hide[1], bar.hide[2], bar.hide[3], m)
                val pcx = (left + right) / 2 - rb / 2 - 16 * d - bs / 2
                place(pauseBtn, pcx - bs / 2, y + (statusH - bs) / 2, pcx + bs / 2, y + (statusH + bs) / 2, m)
                y += statusH
                val readTop = y
                place(readouts, left + 4 * d, y, right - 4 * d, y + readH, m)
                place(readoutsRight, 0f, 0f, 0f, 0f, m)
                y += readH
                place(tools, left + 16 * d, y, right - 16 * d, y + toolH, m)
                y += toolH
                // the open panel lies over the gap and the storage card: nothing moves (#432); a popover under the
                // tools, centred on the readout or tool that opened it and as wide as what it holds (1.4.0, #535)
                val readR = floatArrayOf(left + 4 * d, readTop, right - 4 * d, readTop + readH)
                val toolR = floatArrayOf(left + 16 * d, readTop + readH, right - 16 * d, readTop + readH + toolH)
                val opener = panelOpener(readR, toolR)
                // above the tools where a short screen leaves no panel room under them (1.4.5, #583)
                val below = contentBottom - toolR[3] >= LayoutRules.UP_PANEL_ROOM_DP * d
                placePopover(opener?.let { floatArrayOf(it[0], toolR[1], it[2], toolR[3]) }, toolR, if (below) LayoutRules.Side.BELOW else LayoutRules.Side.ABOVE,
                        floatArrayOf(left, top, right, contentBottom), false, d, m)
                val sw = minOf(220 * d, (right - left) * 0.6f)
                val sy = rows[3] + 6 * d
                // a screen too short for the card (1.4.5, #583): a short chip at the top bar's left instead
                storage.setChip(!card)
                storage.setNarrow(!card && tb.narrow)
                // the open panel covers the card's place: the card steps aside, not drawn through it (#432)
                if (!card)
                    place(storage, bar.chip[0], bar.chip[1], bar.chip[2], bar.chip[3], m)
                else if (panel.isOpen || sy + storH > contentBottom - 4 * d)
                    place(storage, 0f, 0f, 0f, 0f, m)
                else
                    place(storage, (w - sw) / 2, sy, (w + sw) / 2, sy + storH, m)
                place(resBadge, 0f, 0f, 0f, 0f, m)
                // between the bars the toast shows over the readouts, not the picture (#387)
                placeWrap(toast, w / 2f, if (barsUpright) readTop + 4 * d else top + tcH + 12 * d, m)
            } else {
                // 1.2.0 (#479): one control column at the right (record and tools, the mode tabs a
                // slim icon strip at the far edge), the readouts, timecode, histogram, meters and
                // storage in a left column or in strips above and below the picture, and the picture
                // the largest box left, centred, nothing over it but the guides (fit, bars); fill
                // lets the column or strips lie over it, each on a dark backing
                val layoutMode = ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT))
                val fill = layoutMode == ControlRules.PreviewLayout.FILL
                val shape = if (frameVertical()) 1f / frameRatio() else frameRatio()   // the clip's or photo's shape
                val land = ControlRules.landscapeLayout(layoutMode, left, top, right, bottom, shape, d)
                // the tabs at the far edge, through the inset (#363); the screens beside them
                val tr = ControlRules.tabsRect(right, ControlRules.LAND_TABS_DP * d, w)
                val midY0 = (top + bottom) / 2
                // the clock and battery pill at the top of the tab strip, clear of the picture in every sideways layout
                // (1.4.3, #552: over the picture's top middle it covered it), the battery under the clock where it must be
                // (1.4.4, #567: the pill's and the tabs' rects from LayoutRules.sidewaysStrip; #562: in Photo the tabs a tight
                // group of 58 dp each around the shutter, so the ones beside it sit level with it)
                val ps = pillSize(tr[1] - tr[0] - 4 * d)
                val (pr, tabsR) = LayoutRules.sidewaysStrip(tr[0], tr[1], top, h, ps?.get(0) ?: 0f, ps?.get(1) ?: 0f, photo.on, midY0, d)
                if (ps != null) {
                    pillRect = pr
                    place(battery, pr[0], pr[1], pr[2], pr[3], m)
                } else {
                    pillRect = null
                    place(battery, 0f, 0f, 0f, 0f, m)
                }
                place(tabs, tabsR[0], tabsR[1], tabsR[2], tabsR[3], m)
                // one even backing down the whole strip, the tab group or not (1.4.4, #566: turned, past the group the
                // control column's translucent scrim showed)
                place(tabBack, tr[0], 0f, tr[1], h, m)
                place(tabInset, tr[2], 0f, tr[3], h, m)
                for (v in screens())
                    place(v, left, top, tr[0], bottom, m)
                // the control column on the tab strip's own dark backing: one panel, not two
                val col = land.ctrl
                ctrlBack.set(if (turnedNow()) Theme.EDGE_SCRIM else Theme.DEEP, 0f)
                place(ctrlBack, col[0], 0f, tr[1], h, m)   // the tab strip too, which no longer spans the whole column
                place(tools, col[0], top + 8 * d, col[2], bottom - 8 * d, m)
                // the record button in the two middle slots, under the right thumb
                val rb = landscapeRecordSize(bottom - top - 16 * d, d)
                val midY = (top + bottom) / 2
                val colX = (col[0] + col[2]) / 2
                place(record, colX - rb / 2, midY - rb / 2, colX + rb / 2, midY + rb / 2, m)
                // the pause button beside it, in the tab strip's middle (between Video and Media)
                val bs = 40 * d
                val tabX = (tr[0] + tr[1]) / 2
                place(pauseBtn, tabX - bs / 2, midY - bs / 2, tabX + bs / 2, midY + bs / 2, m)
                // the picture
                val p = land.pic
                place(previewHost, p[0], p[1], p[2], p[3], m)
                this@CineActivity.overlay.surroundRatio = if (fill) shape else 0f
                // the backings: graphite beside the picture, translucent where they lie over it (fill)
                val backC = if (fill || turnedNow()) Theme.EDGE_SCRIM else Theme.PANEL
                place(readoutsRight, 0f, 0f, 0f, 0f, m)
                val toolR = floatArrayOf(col[0], top + 8 * d, col[2], bottom - 8 * d)
                val safe = floatArrayOf(left, top, right, bottom)
                if (land.side != lastLandSide) {
                    lastLandSide = land.side
                    ui.post { applyPanelForm() }   // after this pass, never inside it (1.4.1, #543)
                }
                // the free bands beside the picture, for the popovers (1.4.3, #553); unturned only (turned, the picture is
                // the screen's own box)
                // turned (1.4.5, #578), the picture is the screen's own box, seen in the person's frame
                // (1.4.6, #586: left-handed, the layout is worked out unmirrored and flipped as it is placed: the screen's
                // picture box is mirrored back first)
                val picNow = if (turnNow == 0) land.pic
                else LayoutRules.unmirror(LayoutRules.personBox(unturnedPicture(sw.toFloat(), sh.toFloat(), d), turnNow, scrW, scrH), mirrorW)
                bandPic = if (!fill) picNow else null
                // (the strips' layout: between the strip above the picture and the one below it, not over them)
                bands = if (!fill) LayoutRules.freeBands(picNow, safe,
                        if (land.side) land.info[2] - ControlRules.LAND_INSET_DP * d else left, col[0],
                        if (land.side) safe[1] else land.info[3], if (land.side) safe[3] else land.info2[1]) else emptyList()
                // the room over the left readout column, for a column popover no band holds (1.4.4, #561)
                // (1.4.5, #577: ending 6 dp above the rotate and hide buttons at the column's foot; #578: turned layouts too)
                colRoom = if (!fill && land.side) LayoutRules.columnRoom(safe, picNow[0],
                        ControlRules.landscapeInfoRows(land.info[1] + 12 * d, land.info[3] - 12 * d, d)[10], d,
                        land.info[2] - ControlRules.LAND_INSET_DP * d) else null   // (#586: to the column's edge at least)
                if (land.side) layoutLandSide(land, backC, d, m, toolR, safe) else layoutLandStrips(land, backC, d, m, toolR, safe)
            }
            // only the controls turn (1.4.0, #537): with them turned, the picture keeps the box the screen's own layout
            // gives a picture of its shape on the screen, so it neither shrinks nor moves through the turn
            if (turnNow != 0) {
                val box = unturnedPicture(sw.toFloat(), sh.toFloat(), d)
                putScreen(previewHost, box, m)
                // the picture's screen box in the person's frame, for the zoom pill (#563)
                picPerson = LayoutRules.personBox(box, turnNow, scrW, scrH)
                if (ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT)) == ControlRules.PreviewLayout.FILL)
                    this@CineActivity.overlay.surroundRatio = if (LayoutRules.uprightOnScreen(frameVertical(), turnNow)) 1f / frameRatio() else frameRatio()
            }
            placeZoomPill(m)
            onboarding?.let { place(it.view(), 0f, 0f, w, h, m) }
        }

        /** The picture's box on the [sw] x [sh] screen as the screen's own, unturned layout places it (1.4.0, #537). */
        private fun unturnedPicture(sw: Float, sh: Float, d: Float): FloatArray = LayoutRules.screenPicture(
                ControlRules.PreviewLayout.of(Prefs.str(Prefs.PREVIEW_LAYOUT)), sw, sh,
                floatArrayOf(barInsets.left.toFloat(), barInsets.top.toFloat(), barInsets.right.toFloat(), barInsets.bottom.toFloat()),
                frameVertical(), turnNow, frameRatio(), d, Prefs.bool(Prefs.LEFT_HANDED))

        /** [v] at [b] on the screen itself, unturned (1.4.0, #537). */
        private fun putScreen(v: View, b: FloatArray, measure: Boolean) {
            val pl = b[0].roundToInt()
            val pt = b[1].roundToInt()
            val pw = maxOf(0, (b[2] - b[0]).roundToInt())
            val ph = maxOf(0, (b[3] - b[1]).roundToInt())
            if (measure) v.measure(MeasureSpec.makeMeasureSpec(pw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(ph, MeasureSpec.EXACTLY))
            else {
                v.layout(pl, pt, pl + pw, pt + ph)
                if (v.rotation != 0f) v.rotation = 0f
            }
        }

        /** The control that opened the panel, in the person's frame (1.4.0, #535): a readout's cell in [read] or a tool's
         *  slot in [tool] (each left, top, right, bottom as placed); null when neither is shown. */
        private fun panelOpener(read: FloatArray, tool: FloatArray): FloatArray? {
            val cell = panel.openCell()
            if (cell >= 0) readouts.cellRectIn(cell, read[2] - read[0], read[3] - read[1])?.let {
                return floatArrayOf(read[0] + it[0], read[1] + it[1], read[0] + it[2], read[1] + it[3])
            }
            val i = toolOrder().indexOf(panel.openTool())
            if (panel.openTool() >= 0 && i >= 0) tools.slotRect(i, tool[2] - tool[0], tool[3] - tool[1]).let {
                return floatArrayOf(tool[0] + it[0], tool[1] + it[1], tool[0] + it[2], tool[1] + it[3])
            }
            return null
        }

        /** The open panel as a popover on the [side] of its [opener] (else of [fallback]), inside [safe], sized to what it
         *  holds (a [column] or a strip), never moving anything else (1.4.0, #535). */
        private fun placePopover(opener: FloatArray?, fallback: FloatArray, side: LayoutRules.Side, safe: FloatArray, column: Boolean,
                                 d: Float, m: Boolean) {
            if (!panel.isOpen) {
                place(panel.view(), 0f, 0f, 0f, 0f, m)
                return
            }
            // the form was set before this pass (1.4.1, #543); one that doesn't match is set after it
            if (panel.isColumn != column) {
                Log.w(TAG, "popover (#543): the panel's form is set after this layout (wanted ${if (column) "a column" else "a strip"})")
                ui.post { applyPanelForm() }
            }
            val size = panel.popoverSize(panel.isColumn, if (panel.isColumn) safe[3] - safe[1] else safe[2] - safe[0])
            val beside = LayoutRules.popover(opener ?: fallback, size[0], size[1], safe, side, 6 * d)
            // in a free band beside the picture where one holds it, over the picture only where none does (1.4.3, #553)
            val rb = bandPic?.let { LayoutRules.popoverInBand(beside, opener ?: fallback, it, bands, 6 * d) } ?: beside
            // still over the picture: over the left readout column, narrowed to it where it must be (1.4.4, #561)
            val bp = bandPic
            val room = colRoom
            val r0 = if (bp != null && room != null && LayoutRules.overlaps(rb, bp))
                LayoutRules.popoverOverColumn(rb, opener ?: fallback, room, 110 * d) ?: rb else rb
            // opaque over the readouts, whose values showed through (1.4.5, #576)
            panel.setBackingAlpha(LayoutRules.popoverBackingAlpha(r0, rb, room))   // (1.4.6, #587: from where it went)
            // clear of the clock and battery pill (1.4.1, #539); where it can't be, the pill steps aside meanwhile
            val r = LayoutRules.clearOf(r0, pillRect, safe, 6 * d) ?: r0.also { place(battery, 0f, 0f, 0f, 0f, m) }
            if (BuildConfig.DEBUG && !m && r.contentEquals(lastPopover).not()) {
                lastPopover = r
                Log.i(TAG, String.format(Locale.US, "popover (#535): %.0f x %.0f at %.0f,%.0f, %s of %s", r[2] - r[0], r[3] - r[1], r[0], r[1],
                        side.name.lowercase(Locale.US), if (opener == null) "its row" else if (panel.openCell() >= 0) "readout ${panel.openCell()}" else "tool ${panel.openTool()}") +
                        bandPic.let { bp ->
                            when {
                                bp == null -> ""
                                r0 !== rb -> ", over the left readout column (#561)"
                                r0 !== beside -> ", moved into the free band beside the picture (#553)"
                                LayoutRules.overlaps(r0, bp) -> ", over the picture: no band holds it (#553)"
                                else -> ", beside the picture (#553)"
                            }
                        } + (bandPic?.let { p -> String.format(Locale.US, " [picture %.0f,%.0f-%.0f,%.0f, column room %s, turn %d, mirror %.0f]",
                                p[0], p[1], p[2], p[3], colRoom?.joinToString(",") { "%.0f".format(Locale.US, it) } ?: "none", turnNow, mirrorW) } ?: ""))
            }
            place(panel.view(), r[0], r[1], r[2], r[3], m)
        }

        private var lastPopover = FloatArray(0)

        /** Sideways with the readouts in a left column (#479): the timecode with the resolution
         *  badge, the readouts as a 2 x 4 grid, the histogram, the meters, the storage chip with the
         *  battery, and the rotate and hide buttons, on ControlRules.landscapeInfoRows' grid. An open
         *  panel lies over the column below the timecode. */
        private fun layoutLandSide(land: ControlRules.Landscape, backC: Int, d: Float, m: Boolean, toolR: FloatArray, safe: FloatArray) {
            val i = land.info
            val x0 = i[0] + 12 * d
            val x1 = i[2] - 12 * d
            val rows = ControlRules.landscapeInfoRows(i[1] + 12 * d, i[3] - 12 * d, d)
            infoBack.set(backC, 12f)
            infoBack2.set(backC, 12f)
            // in the column, not on the picture (#485); the open panel is a popover beside the column now (1.4.0, #535)
            val toastAt = ControlRules.landscapeToast(land, rows[1], d, false)
            toastSlim(toastAt.getOrElse(5) { 0f } > 0f)   // slim in a low band beside the picture (#501)
            placeWrapIn(toast, toastAt[0], toastAt[1], toastAt[2], m, toastAt[3].toInt())
            toastOverReadouts = toastAt[4] > 0f
            if (cleanUi && !panel.isOpen) {
                // the controls hidden: backings only behind what is left (the timecode; the meters
                // and the show button), not a dark column over the picture (fill)
                place(infoBack, i[0] + 4 * d, rows[0] - 8 * d, i[2] - 4 * d, rows[1] + 8 * d, m)
                place(infoBack2, i[0] + 4 * d, rows[6] - 8 * d, i[2] - 4 * d, rows[11] + 8 * d, m)
            } else {
                place(infoBack, i[0] + 4 * d, i[1] + 4 * d, i[2] - 4 * d, i[3] - 4 * d, m)
                place(infoBack2, 0f, 0f, 0f, 0f, m)
            }
            val badgeW = 42 * d
            place(timecode, x0, rows[0], x1 - badgeW - 4 * d, rows[1], m)
            placeWrap(resBadge, x1 - badgeW / 2, rows[0] + 4 * d, m)
            readouts.setColumns(2)
            // 1.4.0 (#535): the open panel is a popover beside the column, at the readout that opened it, or beside the
            // control column at its tool; nothing in the column steps aside or moves (1.2.1-1.3.x laid it over the
            // column below the timecode, hiding the readouts it belonged to)
            val readR = floatArrayOf(x0 - 6 * d, rows[2], x1, rows[3])
            val opener = panelOpener(readR, toolR)
            val fromCell = panel.openCell() >= 0
            placePopover(opener?.let { if (fromCell) floatArrayOf(i[0], it[1], i[2], it[3]) else floatArrayOf(toolR[0], it[1], toolR[2], it[3]) },
                    if (fromCell) floatArrayOf(i[0], rows[2], i[2], rows[3]) else toolR,
                    if (fromCell) LayoutRules.Side.RIGHT else LayoutRules.Side.LEFT, safe, true, d, m)
            place(readouts, readR[0], readR[1], readR[2], readR[3], m)
            // Photo has no meters or storage: the histogram takes their room, up to 200 dp (1.4.3, #554: the column was half
            // empty beside the picture)
            val photoRoom = meters.visibility != View.VISIBLE && storage.visibility != View.VISIBLE
            place(histogram, x0, rows[4], x1, if (photoRoom) minOf(rows[9], rows[4] + 200 * d) else rows[5], m)
            place(meters, x0, rows[6], x1, rows[7], m)
            // the storage chip the row's whole width: the clock and battery are a pill over the picture's top (1.4.0, #527)
            place(storage, x0, rows[8], x1, rows[9], m)
            val bsz = rows[11] - rows[10]
            place(rotateBtn, x0, rows[10], x0 + bsz, rows[11], m)
            place(hideBtn, x0 + bsz + 10 * d, rows[10], x0 + 2 * bsz + 10 * d, rows[11], m)
        }

        /** Sideways with strips above and below the picture (#479; a 16:10 tablet, or "between the
         *  bars"): the timecode, the readouts in a row and the resolution badge above; the histogram,
         *  the meters, the storage chip, the battery and the rotate and hide buttons below. An open
         *  panel is a column at the picture's left edge, on its own backing. */
        private fun layoutLandStrips(land: ControlRules.Landscape, backC: Int, d: Float, m: Boolean, toolR: FloatArray, safe: FloatArray) {
            val a = land.info
            val b = land.info2
            infoBack.set(backC, 10f)
            infoBack2.set(backC, 10f)
            // in the top strip (#485), as many lines as it holds (#486); the panel is a popover now (1.4.0, #535)
            val toastAt = ControlRules.landscapeToast(land, a[3], d, false)
            toastSlim(false)
            placeWrapIn(toast, toastAt[0], toastAt[1], toastAt[2], m, toastAt[3].toInt())
            toastOverReadouts = toastAt[4] > 0f
            place(infoBack, a[0], a[1] + 2 * d, a[2], a[3] - 2 * d, m)
            place(infoBack2, b[0], b[1] + 2 * d, b[2], b[3] - 2 * d, m)
            val wTop = a[2] - a[0]
            val tcW = minOf(180 * d, wTop * 0.2f)
            val badgeW = 42 * d
            place(timecode, a[0] + 10 * d, a[1] + 6 * d, a[0] + 10 * d + tcW, a[3] - 6 * d, m)
            readouts.setColumns(0)
            place(readouts, a[0] + 20 * d + tcW, a[1] + 2 * d, a[2] - badgeW - 14 * d, a[3] - 2 * d, m)
            placeWrap(resBadge, a[2] - 10 * d - badgeW / 2, a[1] + 12 * d, m)
            val y0 = b[1] + 8 * d
            val y1 = minOf(b[3], b[1] + ControlRules.LAND_BOTTOM_DP * d) - 8 * d   // the strip's own row
            val wb = b[2] - b[0]
            var x = b[0] + 10 * d
            val histW = minOf(170 * d, wb * 0.2f)
            place(histogram, x, y0, x + histW, y1, m)
            x += histW + 10 * d
            val metW = minOf(190 * d, wb * 0.22f)
            place(meters, x, y0, x + metW, y1, m)
            x += metW + 12 * d
            val chipW = minOf(170 * d, wb * 0.18f)
            val cy = (y0 + y1) / 2
            place(storage, x, cy - 13 * d, x + chipW, cy + 13 * d, m)
            val bsz = y1 - y0
            val btnL = b[2] - 10 * d - 2 * bsz - 10 * d
            place(rotateBtn, btnL, y0, btnL + bsz, y1, m)
            place(hideBtn, btnL + bsz + 10 * d, y0, btnL + 2 * bsz + 10 * d, y1, m)
            // 1.4.0 (#535): the open panel is a popover under the readout that opened it, or beside the control column
            // at its tool; nothing steps aside
            val readR = floatArrayOf(a[0] + 20 * d + tcW, a[1] + 2 * d, a[2] - badgeW - 14 * d, a[3] - 2 * d)
            val fromCell = panel.openCell() >= 0
            placePopover(panelOpener(readR, toolR), if (fromCell) readR else toolR,
                    if (fromCell) LayoutRules.Side.BELOW else LayoutRules.Side.LEFT, safe, !fromCell, d, m)
        }

        private fun screens() = listOfNotNull(media?.view(), settings?.view(), slate?.view())

        override fun dispatchDraw(c: Canvas) {
            super.dispatchDraw(c)
            if (SystemClock.uptimeMillis() < flashUntil)
                c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), flashPaint)
        }
    }

    companion object {
        private const val TAG = "Reelmark"
        private const val REQ_LUT = 51
        private const val STATE_TAB = "reelmark_tab"
        private const val STATE_SETTINGS_Y = "reelmark_settings_y"
        private const val STATE_SETTINGS_PANEL = "reelmark_settings_panel"
        /** The level's sensor period: 120 Hz. */
        const val LEVEL_PERIOD_US = 8333
        const val TAB_CAMERA = 0
        const val TAB_MEDIA = 1
        /** How often the take's meter reads the recorder's level (#417). */
        private const val TAKE_METER_MS = 40L
        /** The request for the photos permission Media asks for (#405). */
        private const val REQ_MEDIA_IMAGES = 77
        const val TAB_SETTINGS = 2
        const val C_LENS = 0
        const val C_FPS = 1
        const val C_SHUTTER = 2
        const val C_IRIS = 3
        const val C_ISO = 4
        const val C_WB = 5
        const val C_TINT = 6
        private val CELL_LABELS = arrayOf("LENS", "FPS", "SHUTTER", "IRIS", "ISO", "WB", "TINT")
        /** The readout cells shown (B13): indices into LENS, FPS, SHUTTER, IRIS, ISO, WB, TINT. Pure. */
        fun readoutsShown(key: String): Set<Int> = when (key) {
            "exposure" -> setOf(C_SHUTTER, C_ISO, C_WB)
            "minimal" -> setOf(C_FPS, C_SHUTTER, C_ISO)
            else -> setOf(C_LENS, C_FPS, C_SHUTTER, C_IRIS, C_ISO, C_WB, C_TINT)
        }

        /** The tab bar's slots (#273): Photo, Video, Media, Settings. The screen a slot shows, the
         *  mode it switches to (Photo and Video only), and the slot lit for a screen. Pure. */
        fun barTab(slot: Int) = when (slot) {
            2 -> TAB_MEDIA
            3 -> TAB_SETTINGS
            else -> TAB_CAMERA
        }

        fun barMode(slot: Int): ModeSettings.Mode? = when (slot) {
            0 -> ModeSettings.Mode.PHOTO
            1 -> ModeSettings.Mode.VIDEO
            else -> null
        }

        fun tabBar(tab: Int, photo: Boolean) = when (tab) {
            TAB_MEDIA -> 2
            TAB_SETTINGS -> 3
            else -> if (photo) 0 else 1
        }

        /** The back gesture's order (B9). Pure; unit-tested. */
        fun backStep(slateOpen: Boolean, settingsPageOpen: Boolean, otherTab: Boolean, panelOpen: Boolean): BackStep = when {
            slateOpen -> BackStep.CLOSE_SLATE
            settingsPageOpen -> BackStep.CLOSE_SETTINGS_PAGE
            otherTab -> BackStep.TO_CAMERA
            panelOpen -> BackStep.CLOSE_PANEL
            else -> BackStep.LEAVE
        }

        /** The landscape record button's size (B7): at most 70 dp, and no taller than the two
         *  middle slots of the tool rail ([railH] tall) that are kept for it, so it never covers
         *  the tools above and below. Pure; unit-tested. */
        fun landscapeRecordSize(railH: Float, dp: Float): Float =
                minOf(70 * dp, railH / TOOL_ORDER_LANDSCAPE.size * 2 * 0.92f)

        /** How many slots of the landscape rail are kept for the record button. */
        fun landscapeRecordSlots() = TOOL_ORDER_LANDSCAPE.count { it == -1 }   // -2 is an empty slot (1.4.3)

        const val T_SLATE = 0
        const val T_ZOOM = 1
        const val T_STAB = 2
        const val T_EV = 3
        const val T_FOCUS = 4
        const val T_TOOLS = 5
        const val T_LUT = 6
        const val T_STILL = 7
        // the Photo mode's own tools (#273)
        const val T_DRIVE = 8
        const val T_FORMAT = 9
        const val T_TIMER = 10
        /** The torch, a tool of its own (1.4.3, #556: it was only a chip inside the exposure popover). */
        const val T_TORCH = 11
        private val TOOL_ICONS = intArrayOf(Icons.SLATE, Icons.ZOOM, Icons.STAB, Icons.EXPOSURE, Icons.FOCUS, Icons.TOOLS, Icons.LUT, Icons.STILL,
                Icons.DRIVE, Icons.FORMAT, Icons.TIMER, Icons.TORCH)
        private val TOOL_NAMES = arrayOf("Slate", "Zoom", "Stabilisation", "Exposure", "Focus", "Monitoring tools", "LUT", "Still",
                "Drive", "Format and shape", "Self-timer", "Torch")
        // the torch beside focus in every mode and orientation (1.4.3, #556)
        private val TOOL_ORDER = intArrayOf(T_SLATE, T_ZOOM, T_STAB, T_EV, T_FOCUS, T_TORCH, T_TOOLS, T_LUT, T_STILL)
        private val TOOL_ORDER_PHOTO = intArrayOf(T_DRIVE, T_TIMER, T_FORMAT, T_ZOOM, T_EV, T_FOCUS, T_TORCH, T_TOOLS)
        /** Landscape Photo: as Video's rail, the shutter in the two middle slots; -2 is an empty slot. */
        private val TOOL_ORDER_LANDSCAPE_PHOTO = intArrayOf(T_TOOLS, T_FOCUS, T_TORCH, T_EV, T_DRIVE, -1, -1, T_FORMAT, T_TIMER, T_ZOOM, -2, -2)

        /** The tools shown for a mode and orientation. Pure; unit-tested. */
        fun toolOrderFor(photo: Boolean, landscape: Boolean): IntArray = when {
            photo && landscape -> TOOL_ORDER_LANDSCAPE_PHOTO
            photo -> TOOL_ORDER_PHOTO
            landscape -> TOOL_ORDER_LANDSCAPE
            else -> TOOL_ORDER
        }
        /** In landscape the tool column runs top to bottom with the record button in the middle
         *  (slot 3 is left empty for it; -1). */
        // the record button takes the two middle slots, so it never covers the tools beside it
        // (the real-phone run: they overlapped on a 1080x2340 screen)
        private val TOOL_ORDER_LANDSCAPE = intArrayOf(T_TOOLS, T_FOCUS, T_TORCH, T_EV, T_LUT, -1, -1, T_STILL, T_STAB, T_ZOOM, T_SLATE, -2)

        /** A test hook's file name: letters, digits, dot, dash and underscore only (no folders),
         *  so the file can only land in the app's own files folder (#68). Else null. */
        fun plainName(s: String?): String? = s?.takeIf { it.matches(Regex("[A-Za-z0-9._-]{1,80}")) && !it.startsWith(".") }

        /** True the first time a test name is seen; remembers the last 20 names (#137). */
        fun firstRunOf(name: String): Boolean {
            val names = (Prefs.sp.getString("test_runs", "") ?: "").split("\n").toMutableList()
            if (name in names)
                return false
            names.add(name)
            while (names.size > 20)
                names.removeAt(0)
            Prefs.sp.edit().putString("test_runs", names.joinToString("\n")).apply()
            return true
        }

        /** Every debug failure hook off (#116). */
        fun resetTestHooks() {
            SurfaceTags.forTest = 0
            ClipRecorder.directFailOnceForTest = false
            ClipRecorder.buildDelayForTestMs = 0
            ClipRecorder.testMaxBytes = 0
            ClipRecorder.webmFailConfigureForTest = false
            ClipRecorder.webmFailWriteAtForTest = 0
            ClipRecorder.webmFailStopForTest = false
            ClipRecorder.testFreeBytes = -1
            ClipRecorder.testFailStart = false
            ClipRecorder.testFailProxyStart = false
            ClipRecorder.testProxyMaxBytes = 0
            ClipRecorder.testFailNextPart = false
            FramePipeline.failForTest = false
            FramePipeline.badShaderForTest = false
            FramePipeline.delayForTestMs = 0
            FramePipeline.tiledLutForTest = false
            CameraController2.test_no_extra = false
            // the hooks added in the fix round after cycle 5, which leaked into later runs (#193)
            Stills.oomForTest = false
            ColourController.loadDelayForTestMs = 0
            forceHlgProfileForTest = false
            FramePipeline.pboOomOnceForTest = false
            errorThenDropForTest = false
            errorLoopForTest = false
            failReopenForTest = false
            FramePipeline.hlgRefusedForTest = false
            // not ClipRecorder.hlgSurfaceRefused: that is what the GPU did, not a hook, and it
            // must outlive the app's own rebuilds, or a refusal flips the bit depth for ever (#213)
            ClipRecorder.forceHlgForTest = false
            ClipRecorder.hlgPrepareFailOnceForTest = false
            // the fix round after cycle 10
            encoderDelayForTestMs = 0
            ClipRecorder.testProxyDelayMs = 0
            FramePipeline.releaseMidCopyForTest = false
            OverlayDrawer.testFacesForTest = false
        }

        /** Where the bit depth last found for a codec setting is kept (#204): a 10-bit codec this
         *  phone records as H.264 (a rate or size its 10-bit encoder can't take, no 10-bit surfaces,
         *  no HLG) starts on 8-bit surfaces next time, without a rebuild at every start. */
        fun tenBitKey(codecKey: String) = "pipeline_ten_bit_$codecKey"

        /** The extras of a record or self-test running when the app rebuilt its own screen: carried
         *  into the rebuilt one whole, hooks and settings included (#204, #216). */
        private var carriedExtras: Bundle? = null

        /** Debug test hook (error_drop): see errorThenDrop (#201). */
        @Volatile var errorThenDropForTest = false

        /** Debug test hooks: a camera error 1 s after every set-up (error_loop, #208); every
         *  reopen after an error fails to open (fail_reopen, #209). */
        @Volatile var errorLoopForTest = false
        @Volatile var failReopenForTest = false

        /** Debug builds' test hook (force_hlg_profile): ask for HLG10 on any lens, so the session
         *  path that carries a dynamic range can be seen on a lens that doesn't list it (#185). */
        @Volatile var forceHlgProfileForTest = false

        /** Debug test hook (encoder_delay_ms): rm-codecs builds the encoder list this much later,
         *  so the codec decision waits for it (#226, #227). */
        @Volatile var encoderDelayForTestMs = 0L

        /** Where the clip size a lens and resolution need from the pipeline stream is remembered (#113). */
        fun needKey(l: LensCatalog.Lens) = "stream_need_" + l.cameraId + "_" + (l.physicalId ?: "") + "_" + Prefs.str(Prefs.QUALITY)

        /** Where the preview stream's shape for a lens (and the chosen resolution) is remembered. */
        fun lensKey(l: LensCatalog.Lens) = "stream_aspect_" + l.cameraId + "_" + (l.physicalId ?: "") + "_" + Prefs.str(Prefs.QUALITY)

        fun applyTint() {
            CameraController2.white_balance_tint = if (Prefs.bool(Prefs.WB_AUTO)) 0 else Prefs.integer(Prefs.TINT)
        }

        fun shutterText(ns: Long, fps: Int, angle: Boolean): String {
            if (angle) {
                val deg = ns / 1e9 * fps * 360.0
                return String.format(Locale.US, if (deg >= 100) "%.0f°" else "%.1f°", deg)
            }
            if (ns >= 500_000_000L)
                return String.format(Locale.US, "%.1fs", ns / 1e9)
            return "1/" + (1e9 / ns).roundToLong()
        }

        fun audioSource() = when (Prefs.str(Prefs.AUDIO_SRC)) {
            "mic" -> MediaRecorder.AudioSource.MIC
            "unprocessed" -> MediaRecorder.AudioSource.UNPROCESSED
            "voice" -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
            "auto" -> MediaRecorder.AudioSource.DEFAULT
            else -> MediaRecorder.AudioSource.CAMCORDER
        }
    }
}
