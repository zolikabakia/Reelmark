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
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.FramePipeline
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
    private lateinit var tools: Hud.IconBar
    internal lateinit var tabs: Hud.TabBar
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

    internal fun pipelineOrNull(): FramePipeline? = if (::pipeline.isInitialized) pipeline else null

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
    internal var testHoldMs = 2500L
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
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            onBackInvokedDispatcher.registerOnBackInvokedCallback(android.window.OnBackInvokedDispatcher.PRIORITY_DEFAULT, backCallback)
        Theme.init(this)
        Prefs.init(this)
        // the look chosen in Settings (B13), before any view is made
        Theme.applyLook(Prefs.str(Prefs.ACCENT_COLOR), Prefs.str(Prefs.OVERLAY_OPACITY).toIntOrNull() ?: 70)
        ClipNotes.init(this)
        readTestExtras(intent, savedInstanceState)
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
        LutLibrary.init(this)
        colour = ColourController(this)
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
                if (::preview.isInitialized && preview.cameraController != null && !sessionUsesPipeline()) {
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

        lenses = LensCatalog(this)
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
        settingsReplaced()   // saved settings may predate this lens's limits (#80)

        landscape = resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        orientation = object : OrientationEventListener(this) {
            override fun onOrientationChanged(deg: Int) {
                if (deg == ORIENTATION_UNKNOWN)
                    return
                // hysteresis, and no skipped jumps (a flip between landscape sides counts, #76)
                val upright = heldUpright()
                deviceOrientation = OrientationMath.next(deviceOrientation, deg)
                if (heldUpright() != upright) ui.post { clipShapeChanged() }
            }
        }
        buildViews()
        setContentView(root)
        applySystemBars()

        app = CineAppInterface(this, this)
        preview = Preview(app, previewHost)
        colour.attach(previewHost)   // the LUT preview, above the engine's picture, below its overlay
        overlay.attach(preview)
        audio = AudioMeter({ l, r -> meters.set(l, r) })
        SettingsScreen.applyOrientationLock(this)
        SettingsScreen.applyPreviewTransform(this)

        if (!hasCameraPermission() || !Prefs.bool(Prefs.ONBOARDED))
            showOnboarding()
        Prefs.put(Prefs.TORCH, false)   // the torch never comes back on by itself at start
        colour.refresh()
        refreshAll()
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
        val testName = intent?.run { getStringExtra("record_test") ?: getStringExtra("self_test") ?: getStringExtra("screenshot") }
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
        testLens = intent.getIntExtra("lens", -1)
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
        // any test: the first prepare reopens the camera, as an HLG10 decision does (#243)
        reopenOnceForTest = intent.getBooleanExtra("reopen_once", false)
        // any test: two test faces drawn as detected ones, with Show detected faces on (#225)
        OverlayDrawer.testFacesForTest = intent.getBooleanExtra("test_faces", false)
        if (recordTestPath != null) with(intent) {
            ClipRecorder.testMaxBytes = getLongExtra("max_bytes", 0)
            ClipRecorder.testFreeBytes = getLongExtra("free_bytes", -1)
            ClipRecorder.testFailStart = getBooleanExtra("fail_start", false)
            ClipRecorder.testFailProxyStart = getBooleanExtra("fail_proxy_start", false)
            ClipRecorder.testProxyMaxBytes = getLongExtra("proxy_max_bytes", 0)
            ClipRecorder.testFailNextPart = getBooleanExtra("fail_next_part", false)
            ClipRecorder.testProxyDelayMs = getLongExtra("proxy_delay_ms", 0)   // #244
            FramePipeline.failForTest = getBooleanExtra("fail_gl", false)
            FramePipeline.badShaderForTest = getBooleanExtra("bad_shader", false)
            FramePipeline.delayForTestMs = getLongExtra("gl_delay_ms", 0)
            CameraController2.test_no_extra = getBooleanExtra("no_surface", false)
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

        timecode = Hud.Timecode(this)
        root.addView(timecode)
        battery = label(12f)
        root.addView(battery)
        resBadge = label(11f)
        resBadge.setBackgroundColor(0xCC000000.toInt())
        resBadge.setPadding(Theme.dpi(5f), Theme.dpi(1f), Theme.dpi(5f), Theme.dpi(1f))
        root.addView(resBadge)

        histogram = Hud.Histogram(this)
        meters = Hud.Meters(this)
        storage = Hud.Storage(this)
        record = Hud.RecordButton(this)
        record.setOnClickListener { toggleRecording() }
        root.addView(histogram)
        root.addView(meters)
        root.addView(storage)

        readouts = Hud.ReadoutStrip(this)
        readoutsRight = Hud.ReadoutStrip(this)
        readouts.setOnItem { _, i -> panel.toggleCell(i) }
        readoutsRight.setOnItem { _, i -> panel.toggleCell(C_ISO + i) }
        root.addView(readouts)
        root.addView(readoutsRight)

        tools = Hud.IconBar(this)
        tools.setOnItem { _, i ->
            val t = if (landscape) TOOL_ORDER_LANDSCAPE[i] else i
            if (t >= 0)
                onToolTapped(t)
        }
        root.addView(tools)
        root.addView(record)

        panel = ControlPanel(this)
        root.addView(panel.view())

        tabs = Hud.TabBar(this)
        tabs.setOnItem { _, i -> showTab(i) }
        root.addView(tabs)

        toast = label(14f)
        toast.setBackgroundColor(0xE0201E1C.toInt())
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
        val l = landscape
        // upright with a vertical picture, the readouts and tools lie over the picture, as in landscape
        val over = l || clipVertical()
        shapeShown = clipVertical()
        readouts.setOverlay(over)
        readoutsRight.setOverlay(l)
        readoutsRight.visibility = if (l) View.VISIBLE else View.GONE
        histogram.setCard(!over)
        meters.setCard(!over)
        storage.setCard(!over)
        tools.setVertical(l)
        tools.setOverlay(over && !l)
        if (l) {
            tools.setIcons(TOOL_ORDER_LANDSCAPE.map { TOOL_ICONS.getOrElse(it) { 0 } }.toIntArray(),
                    TOOL_ORDER_LANDSCAPE.map { TOOL_NAMES.getOrElse(it) { "" } }.toTypedArray())
        } else {
            tools.setIcons(TOOL_ORDER.map { TOOL_ICONS[it] }.toIntArray(), TOOL_ORDER.map { TOOL_NAMES[it] }.toTypedArray())
        }
        timecode.setTextScale(if (l) 0.82f else 1f)
        tabs.setVertical(l)
        resBadge.visibility = if (l) View.VISIBLE else View.GONE
        panel.setLandscape(l)
        refreshTools()
        refreshReadouts()
    }

    private fun applySystemBars() {
        val c = window.insetsController ?: return
        c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        c.hide(WindowInsets.Type.navigationBars())
        if (landscape) c.hide(WindowInsets.Type.statusBars()) else c.show(WindowInsets.Type.statusBars())
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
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
        ui.post { keepPictureUpright() }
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

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit

        override fun onDisplayRemoved(displayId: Int) = Unit

        override fun onDisplayChanged(displayId: Int) {
            val r = display?.rotation ?: -1
            if (r != lastRotation) {
                lastRotation = r
                keepPictureUpright()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        recovery.reset()   // back to the app: a camera that gave up is tried afresh (#209)
        getSystemService(DisplayManager::class.java).registerDisplayListener(displayListener, ui)
        if (orientation.canDetectOrientation())
            orientation.enable()
        publishPipelineSurface()   // this screen's surface, before the camera opens (#77)
        // live positions for the clips while the screen is open (#62); a moment after the screen
        // shows, so the location service's binder calls never delay the camera at start
        ui.postDelayed(startLocation, 1000)
        if (hasCameraPermission() && Prefs.bool(Prefs.ONBOARDED))
            preview.onResume()
        onboarding?.refresh()   // back from the system settings page (#52)
        updateTone()
        startTicker()
        startAudio()
        ui.postDelayed(startLevelLater, 600)   // the level (B12): after the camera starts, never before it
        if (tab == TAB_MEDIA)
            media?.reload()
    }

    override fun onPause() {
        resumed = false
        getSystemService(DisplayManager::class.java).unregisterDisplayListener(displayListener)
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
            if (!backOnce()) moveTaskToBack(true)   // leave the app, as Android does for a root screen
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (!backOnce()) @Suppress("DEPRECATION") super.onBackPressed()
    }

    private fun isVolumeRecord(keyCode: Int) = (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) &&
            Prefs.bool(Prefs.VOLUME_RECORD) && tab == TAB_CAMERA

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (isVolumeRecord(keyCode) || keyCode == KeyEvent.KEYCODE_CAMERA || keyCode == KeyEvent.KEYCODE_MEDIA_RECORD) {
            if (event.repeatCount == 0)
                toggleRecording()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean = isVolumeRecord(keyCode) || super.onKeyUp(keyCode, event)

    // ------------------------------------------------------------------------------------------
    // tabs

    internal fun cameraTabVisible() = tab == TAB_CAMERA && resumed

    internal fun showTab(t: Int) {
        if (isRecording && t != TAB_CAMERA) {
            showToast("Stop recording first")
            return
        }
        tab = t
        tabs.setCurrent(t)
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
            s.view().visibility = View.VISIBLE
            s.refresh()
        } else {
            settings?.view()?.visibility = View.GONE
        }
        root.requestLayout()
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

    internal fun refreshTools() {
        if (!::tools.isInitialized || !::panel.isInitialized)
            return
        val order = if (landscape) TOOL_ORDER_LANDSCAPE else TOOL_ORDER
        order.forEachIndexed { i, t ->
            if (t < 0) return@forEachIndexed
            val sel = panel.openTool() == t || (t == T_TOOLS && anyMonitorToolOn()) || (t == T_LUT && colour.plan.active)
            val auto = when (t) {
                T_EV -> autoExposure()
                T_FOCUS -> Prefs.bool(Prefs.FOCUS_AUTO)
                else -> false
            }
            tools.setState(i, sel, auto)
        }
    }

    private fun anyMonitorToolOn() = ControlPanel.TOOL_KEYS.any { Prefs.bool(it) }

    internal fun autoExposure() = Prefs.bool(Prefs.SHUTTER_AUTO) && Prefs.bool(Prefs.ISO_AUTO)

    /** Histogram / zebra / focus assist need the engine's small preview copy. */
    internal fun applyAnalysis() {
        if (!::preview.isInitialized)
            return
        val hist = Prefs.bool(Prefs.SHOW_HISTOGRAM)
        val zebra = Prefs.bool(Prefs.T_ZEBRA)
        val peak = Prefs.bool(Prefs.T_PEAK)
        if (hist || zebra || peak) preview.enablePreviewBitmap(true, false) else preview.disablePreviewBitmap()
        if (hist) preview.enableHistogram(Preview.HistogramType.HISTOGRAM_TYPE_RGB) else preview.disableHistogram()
        if (zebra) preview.enableZebraStripes(Prefs.integer(Prefs.T_ZEBRA_PCT) * 255 / 100, 0xFF000000.toInt(), 0xFFFFFFFF.toInt())
        else preview.disableZebraStripes()
        if (peak) preview.enableFocusPeaking() else preview.disableFocusPeaking()
    }

    // ------------------------------------------------------------------------------------------
    // lens and limits

    internal fun selectLens(l: LensCatalog.Lens) {
        // one decision (LensTaps.select): nothing during a take; a tap back to the lens already
        // chosen cancels a tap waiting (#207); while a camera opens or closes (#211) the engine would ignore a
        // change, so the app changes nothing either and the tap waits (#197)
        when (lensTaps.select(l, currentLens, preview.isCameraBusy, isRecording)) {
            LensTaps.Action.NOTHING -> return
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
        hi = minOf(hi, 1_000_000_000L / maxOf(1, Prefs.integer(Prefs.FPS)))
        return maxOf(hi, expMin())
    }

    internal fun clampIso(iso: Int) = maxOf(isoMin(), minOf(isoMax(), iso))

    internal fun clampExposure(ns: Long) = maxOf(expMin(), minOf(expMax(), ns))

    /** Before a camera opens: the recording pipeline's stream size and lens correction for it. */
    internal fun applyLensOutputs() {
        val l = currentLens ?: return
        recorder.unprepare()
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
        cells[C_FPS].value = fps.toString()
        cells[C_FPS].enabled = !rec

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
        val k = if (wbAuto && cc != null && cc.captureResultHasWhiteBalanceTemperature())
            (cc.captureResultWhiteBalanceTemperature() / 50f).roundToInt() * 50 else Prefs.integer(Prefs.WB_K)
        cells[C_WB].value = "${k}K"
        cells[C_WB].auto = wbAuto
        cells[C_WB].locked = wbLock
        val tint = Prefs.integer(Prefs.TINT)
        cells[C_TINT].value = (if (tint > 0) "+" else "") + tint
        cells[C_TINT].auto = wbAuto
        cells[C_TINT].locked = wbLock

        val open = if (::panel.isInitialized) panel.openCell() else -1
        cells.forEachIndexed { i, c -> c.selected = i == open }
        if (landscape) {
            readouts.setCells(cells.copyOfRange(0, 4), shownWeights(floatArrayOf(1.1f, 0.8f, 1.3f, 1f), 0))
            readoutsRight.setCells(cells.copyOfRange(4, 7), shownWeights(floatArrayOf(0.9f, 1.3f, 0.9f), 4))
        } else {
            readouts.setCells(cells, shownWeights(floatArrayOf(1.15f, 0.8f, 1.35f, 1.05f, 0.95f, 1.35f, 0.85f), 0))
        }
        if (cc != null)
            resBadge.text = "${preview.videoProfile.videoFrameHeight}p"
    }

    internal fun refreshAll() {
        refreshReadouts()
        refreshTools()
        if (::panel.isInitialized)
            panel.refresh()
        val camera = tab == TAB_CAMERA
        histogram.visibility = visibleIf(Prefs.bool(Prefs.SHOW_HISTOGRAM) && camera)
        meters.visibility = visibleIf(Prefs.bool(Prefs.SHOW_METERS) && camera)
        storage.visibility = visibleIf(Prefs.bool(Prefs.SHOW_STORAGE) && camera)
        battery.visibility = visibleIf(Prefs.bool(Prefs.SHOW_BATTERY))
        meters.setReference(if (Prefs.str(Prefs.METER).endsWith("20")) -20 else -18)
        applyAnalysis()
        root.requestLayout()
    }

    private fun visibleIf(b: Boolean) = if (b) View.VISIBLE else View.GONE

    /** The readouts' widths with the hidden ones at 0 (Settings > Readouts shown, B13); cells
     *  [first].. of the full row. A hidden cell takes no room, isn't drawn or tapped. */
    private fun shownWeights(w: FloatArray, first: Int): FloatArray {
        val shown = readoutsShown(Prefs.str(Prefs.READOUTS))
        return FloatArray(w.size) { if (first + it in shown) w[it] else 0f }
    }

    /** Lays the screen out again (a Settings change to the layout, B13). */
    internal fun relayout() = root.requestLayout()

    // ------------------------------------------------------------------------------------------
    // recording

    // Recording state, kept on the UI thread (#31): the recorder thread reports back through
    // onStarted / onStopped / onStartFailed / onIdle, and presses in between are decided here.
    internal var recState = RecState.IDLE
        private set

    private fun setRecState(s: RecState) {
        recState = s
        record.set(s == RecState.STARTING || s == RecState.RECORDING, warnDrop && s == RecState.RECORDING)
        record.alpha = if (s == RecState.STOPPING) 0.5f else 1f
    }

    /** True from the press that starts a clip until that clip is finished: the camera, lens,
     *  tabs and settings that would disturb it stay locked. */
    internal val isRecording get() = recState.busy

    /** The shape of the take being recorded, kept for its whole length; null when idle. */
    private var recordingVertical: Boolean? = null

    /** Whether the phone is held upright now (the motion sensor, else the screen). */
    internal fun heldUpright() = ClipShape.heldUpright(deviceOrientation, landscape)

    /** Whether the clip is vertical (9:16): Settings > Clip shape, by default as the phone is
     *  held (the real-phone run's highest finding); a take keeps the shape it started with. */
    internal fun clipVertical(): Boolean = recordingVertical
            ?: ClipShape.vertical(ClipShape.Mode.of(Prefs.str(Prefs.CLIP_SHAPE)), deviceOrientation, landscape)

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
        val v = clipVertical()
        if (v == shapeShown) return
        shapeShown = v
        Log.i(TAG, "clip shape now ${if (v) "vertical 9:16" else "landscape 16:9"} (held ${if (heldUpright()) "upright" else "sideways"})")
        applyOrientation()
        root.requestLayout()
        if (::preview.isInitialized && preview.cameraController != null)
            keepPictureUpright()
        prepareRecorder()
    }

    /** What the next clip looks like (size, rate, codec, sound, proxy), from the settings and
     *  the camera's video profile. The clip is 16:9 or 9:16 (ClipShape), the full picture of
     *  that shape, never a small part of it scaled up (the real-phone run). */
    private fun recordSpec(): ClipRecorder.Spec {
        val vp = preview.videoProfile
        val vertical = clipVertical()
        val size = ClipShape.size(wantedLong(), pipeline.inputWidth, pipeline.inputHeight, heldUpright(), vertical)
        val ow = maxOf(size.first, size.second)
        val oh = minOf(size.first, size.second)
        val fps = Prefs.integer(Prefs.FPS)
        val area = ow.toDouble() * oh / maxOf(1.0, vp.videoFrameWidth.toDouble() * vp.videoFrameHeight)
        val channels = if (Prefs.str(Prefs.CHANNELS) == "mono") 1 else 2
        val rate = Prefs.str(Prefs.SAMPLE_RATE)
        return ClipRecorder.Spec(
                width = if (vertical) oh else ow,
                height = if (vertical) ow else oh,
                fps = fps,
                // "auto": the camera profile's bitrate scaled to the clip; else the chosen Mbit/s
                bitrate = Formats.bitrate(Prefs.str(Prefs.BITRATE),
                        (vp.videoBitRate * area * fps / maxOf(1, vp.videoFrameRate)).coerceIn(2_000_000.0, 200_000_000.0).toInt()),
                // HEVC wanted; whether the phone can encode it is decided on the recorder thread, never
                // here on the UI thread (#115), and never silently H.264 for an early press (#136)
                codec = Formats.VideoCodec.of(Prefs.str(Prefs.CODEC)),
                cameraId = currentLens?.cameraId ?: "",
                audio = app.getRecordAudioPref(),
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
        if (!::recorder.isInitialized || !cameraOpen() || !resumed || isRecording ||
                !pipeline.isOk)   // quietly wait for the GL pipeline (#85)
            return
        // bit depth and HLG10 as the clip will really be recorded (#204, #205); the clip is
        // prepared once the rebuilt screen or the reopened camera is up
        if (matchRecordedCodec())
            return
        recorder.setLocation(app.getLocation())
        val s = recordSpec()
        lastSpec = s
        recorder.prepare(s)   // the readout picks the new spec up at its next tick
    }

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
        var rot = deviceOrientation
        if (rot < 0)
            rot = (360 - 90 * (display?.rotation ?: 0)) % 360
        if (Prefs.bool(Prefs.FLIP))
            rot = (rot + 180) % 360
        return rot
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
        if (!sessionUsesPipeline()) {
            // the camera session doesn't feed the recording pipeline (#33): a take would have
            // no picture and take seconds to give up
            showToast("Recording isn't available with this camera setting")
            return
        }
        // whether this take really has a proxy: the recorder drops one it can't prepare, so the
        // press rule, the notes and the proxy's look go by the prepared take (#215)
        val hasProxy = TakeProxy.atPress(recorder.preparedProxy, Prefs.bool(Prefs.PROXY))
        // 'Look in clip' records the look from the first frame: not before the GPU has it (#160)
        colour.pressRefusal(hasProxy)?.let {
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
        recordingVertical = lastSpec?.let { it.height > it.width } ?: clipVertical()
        recorder.start(pressUptime, nw, nh, recordRotation(), mirror, CineAppInterface.clipName(), plan.active, plan.recordLut, proxyLut)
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
        refreshReadouts()
        startAudio()
    }

    private val recListener = object : ClipRecorder.Listener {
        override fun onStarted(pressToStartMs: Long) {
            lastPressToStart = pressToStartMs
            resetFrameWatch()   // each clip watches its own frames (#58)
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

        override fun onStopped(uri: Uri?, durationMs: Long) {
            if (recState != RecState.STOPPING)
                autoStopUptime = SystemClock.uptimeMillis()   // the clip stopped by itself
            lastClipMs = durationMs
            if (preview.isWhiteBalanceLocked && !Prefs.bool(Prefs.WB_LOCK))
                preview.toggleWhiteBalanceLock()
            indicator(false)
            if (uri != null)   // the slate as it was at the press (#106)
                SlateScreen.rememberClip(uri.toString(), takeSlate(), partsSaved == 0)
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
            timecode.set(if (rec) recorder.elapsedMs() else lastClipMs, fps, rec)
            if (histogram.visibility == View.VISIBLE)
                histogram.set(preview.histogram)
            if (rec) {
                val amp = recorder.maxAmplitude()
                val db = if (amp <= 0) -90f else (20 * log10(amp / 32767.0)).toFloat()
                meters.set(db, db)
                watchFrames(fps)
            }
            val now = SystemClock.uptimeMillis()
            if (now - lastSlow > 1000) {
                lastSlow = now
                refreshStorage(rec)
                if (rec)
                    guardStorage()
                refreshBattery()
                if (!panel.isDragging)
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

    private fun refreshBattery() {
        if (battery.visibility != View.VISIBLE)
            return
        val pct = getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        battery.text = if (pct >= 0) "▮ $pct%" else ""
    }

    // ------------------------------------------------------------------------------------------
    // audio meters while not recording

    internal fun startAudio() {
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
                    val ok = tabs.clickNodeForTest(TAB_MEDIA)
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
        // The recording stream must have the preview stream's shape: the camera crops the sensor
        // per shape, so another shape would frame the clip differently from the preview.
        // The pipeline is set up in the background; if the camera session was built before it
        // existed, build it again so recording gets frames (rare: the camera takes longer).
        // Compare with THIS screen's pipeline surface: a session built with an older screen's
        // surface is no good either (#77).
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
        screenshotPath?.let {
            screenshotPath = null
            // about 120 frames at 60 Hz
            ui.postDelayed({ saveScreenshot(it) { finish() } }, 2000)
        }
        selfTestPath?.let {
            selfTestPath = null
            SelfTest(this, it).start()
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
        Log.i(TAG, "clip ${spec.width}x${spec.height} (${if (spec.height > spec.width) "vertical" else "landscape"}), " +
                "${(ClipShape.share(spec.width, spec.height, pipeline.inputWidth, pipeline.inputHeight) * 100).roundToInt()}% of the " +
                "${pipeline.inputWidth}x${pipeline.inputHeight} stream, not scaled up")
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
        canvas.save()
        canvas.translate(l, t)
        overlay.draw(canvas, (r - l).roundToInt(), (b - t).roundToInt(), l, t, w, h)
        canvas.restore()
    }

    // ---- the level (B12): the gravity sensor, while the camera screen is shown ----

    private val levelListener = object : android.hardware.SensorEventListener {
        override fun onSensorChanged(e: android.hardware.SensorEvent) {
            val rot = display?.rotation ?: 0
            // a little smoothing, so the line doesn't shiver
            val roll = Level.roll(e.values[0], e.values[1], rot)
            val tilt = Level.tilt(e.values[0], e.values[1], e.values[2])
            overlay.levelRoll = if (overlay.levelKnown) overlay.levelRoll * 0.7f + roll * 0.3f else roll
            overlay.levelTilt = if (overlay.levelKnown) overlay.levelTilt * 0.7f + tilt * 0.3f else tilt
            overlay.levelKnown = true
        }

        override fun onAccuracyChanged(s: android.hardware.Sensor?, accuracy: Int) = Unit
    }

    /** The level's roll and tilt now, in degrees; null before the sensor has reported (B12). */
    internal fun levelNow(): Pair<Double, Double>? =
            if (overlay.levelKnown) Math.round(overlay.levelRoll * 10) / 10.0 to Math.round(overlay.levelTilt * 10) / 10.0 else null

    private val startLevelLater = Runnable { if (resumed) startLevel() }

    private fun startLevel() {
        val sm = getSystemService(android.hardware.SensorManager::class.java) ?: return
        val s = sm.getDefaultSensor(android.hardware.Sensor.TYPE_GRAVITY) ?: sm.getDefaultSensor(android.hardware.Sensor.TYPE_ACCELEROMETER) ?: return
        sm.registerListener(levelListener, s, android.hardware.SensorManager.SENSOR_DELAY_UI)
    }

    private fun stopLevel() {
        getSystemService(android.hardware.SensorManager::class.java)?.unregisterListener(levelListener)
        overlay.levelKnown = false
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

            override fun onLongPress(e: MotionEvent) {
                longPressed = true
                onPictureHold(e.x, e.y)
            }
        })
    }

    override fun onPreviewTouch(event: MotionEvent) {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            longPressed = false
            tapped = false
        }
        pictureGestures.onTouchEvent(event)
        if (event.actionMasked != MotionEvent.ACTION_UP)
            return
        if (panel.isOpen) {   // a tap with a panel open only closes it
            panel.close()
            Preview.reelmark_touch_consumed = true
            return
        }
        if (longPressed) {   // the long press was the action; its lift focuses nothing
            Preview.reelmark_touch_consumed = true
            return
        }
        if (!tapped) return   // a swipe: the engine ignores it too
        val tap = TouchRules.Tap.of(Prefs.str(Prefs.TAP_ACTION))
        when (TouchRules.tap(Prefs.bool(Prefs.TOUCH_ON), tap, aeAfLocked)) {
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
            else -> Preview.reelmark_touch_consumed = true
        }
    }

    private fun onPictureHold(x: Float, y: Float) {
        val hold = TouchRules.Hold.of(Prefs.str(Prefs.HOLD_ACTION))
        when (TouchRules.hold(Prefs.bool(Prefs.TOUCH_ON), hold, aeAfLocked)) {
            TouchRules.Act.LOCK -> lockAeAf(x, y)
            TouchRules.Act.UNLOCK -> releaseAeAf()
            else -> Unit
        }
    }

    /** AE/AF lock: the distance autofocus found is held (manual focus at it) and auto exposure
     *  is locked where the lens can; "AE/AF lock" shows on the picture until released. */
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
        overlay.setLock(x, y, if (canAe) "AE/AF lock" else "AF lock")
        Log.i(TAG, "AE/AF lock on (AE lock ${if (canAe) "on" else "not offered by this lens"})")
        refreshAll()
    }

    private fun releaseAeAf() {
        if (!aeAfLocked) return
        aeAfLocked = false
        Prefs.put(Prefs.FOCUS_AUTO, autoBeforeLock)
        Prefs.put(Prefs.AE_LOCK, aeLockBeforeLock)
        panel.applyFocus()
        applyRequestKeys()
        overlay.clearLock()
        Log.i(TAG, "AE/AF lock released")
        showToast("AE/AF lock released")
        refreshAll()
    }

    override fun onZoomGesture(zoom: Int) {
        Prefs.put(Prefs.ZOOM, zoom)
        panel.refresh()
    }

    // ------------------------------------------------------------------------------------------
    // messages

    private val hideToast = Runnable { toast.visibility = View.GONE }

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
            val bars = wi.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            val nav = wi.getInsetsIgnoringVisibility(WindowInsets.Type.navigationBars())
            // the navigation bar is hidden; keep only cutout and status bar space
            barInsets = Insets.of(bars.left, bars.top, bars.right, minOf(bars.bottom, if (nav.bottom > 0) bars.bottom else 0))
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

        private fun place(v: View, l0: Float, t: Float, r0: Float, b: Float, measure: Boolean) {
            val l = if (mirrorW > 0) mirrorW - r0 else l0
            val r = if (mirrorW > 0) mirrorW - l0 else r0
            val pl = l.roundToInt()
            val pt = t.roundToInt()
            val pr = r.roundToInt()
            val pb = b.roundToInt()
            if (measure)
                v.measure(MeasureSpec.makeMeasureSpec(maxOf(0, pr - pl), MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(maxOf(0, pb - pt), MeasureSpec.EXACTLY))
            else
                v.layout(pl, pt, pr, pb)
        }

        private fun placeWrap(v: View, cx0: Float, top: Float, measure: Boolean) {
            val cx = if (mirrorW > 0) mirrorW - cx0 else cx0
            if (measure) {
                v.measure(MeasureSpec.makeMeasureSpec(if (width > 0) width else 4000, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
            } else {
                val w = v.measuredWidth
                val h = v.measuredHeight
                v.layout((cx - w / 2f).roundToInt(), top.roundToInt(), (cx + w / 2f).roundToInt(), (top + h).roundToInt())
            }
        }

        /** Upright with a vertical clip (the real-phone run's highest finding): the 9:16 picture as
         *  wide as the screen and as tall as fits above the tabs, showing the whole frame being
         *  recorded, with the controls lying over it: timecode and readouts at the top; the panel,
         *  tools and the record row at the bottom (below the picture where the screen leaves room). */
        private fun layoutUprightVertical(left: Float, top: Float, right: Float, contentBottom: Float, d: Float, m: Boolean) {
            val maxW = right - left
            val maxH = contentBottom - top
            var pvW = maxW
            var pvH = pvW * 16f / 9f
            if (pvH > maxH) {
                pvH = maxH
                pvW = pvH * 9f / 16f
            }
            val pl = left + (maxW - pvW) / 2
            val pt = top
            val pr = pl + pvW
            val pb = pt + pvH
            place(previewHost, pl, pt, pr, pb, m)
            val cx = (pl + pr) / 2
            val tcH = 46 * d
            val tcW = minOf(240 * d, pvW * 0.55f)
            place(timecode, cx - tcW / 2, pt + 2 * d, cx + tcW / 2, pt + tcH, m)
            place(battery, pl + 10 * d, pt + 14 * d, pl + 110 * d, pt + 38 * d, m)
            val readH = 54 * d
            place(readouts, pl + 4 * d, pt + tcH, pr - 4 * d, pt + tcH + readH, m)
            place(readoutsRight, 0f, 0f, 0f, 0f, m)
            val sw = minOf(200 * d, pvW * 0.42f)
            val sh = 48 * d
            val st = pt + tcH + readH + 4 * d
            place(storage, pr - sw - 6 * d, st, pr - 6 * d, st + sh, m)
            place(resBadge, 0f, 0f, 0f, 0f, m)
            // the record row: right below the picture where the screen leaves room, else over it
            val rowH = 84 * d
            val rowTop = minOf(pb, contentBottom - rowH)
            val sideW = pvW * 0.27f
            place(histogram, pl + 8 * d, rowTop + 10 * d, pl + 8 * d + sideW, rowTop + rowH - 10 * d, m)
            place(meters, pr - 8 * d - sideW, rowTop + 10 * d, pr - 8 * d, rowTop + rowH - 10 * d, m)
            val rb = 70 * d
            place(record, cx - rb / 2, rowTop + (rowH - rb) / 2, cx + rb / 2, rowTop + (rowH + rb) / 2, m)
            val toolH = 50 * d
            val toolTop = rowTop - toolH
            place(tools, pl + 8 * d, toolTop, pr - 8 * d, rowTop, m)
            val panelH = 124 * d
            place(panel.view(), pl, toolTop - 6 * d - panelH, pr, toolTop - 6 * d, m)
            placeWrap(toast, cx, st + sh + 8 * d, m)
        }

        private fun layoutChildren(fw: Int, fh: Int, m: Boolean) {
            mirrorW = if (landscape && Prefs.bool(Prefs.LEFT_HANDED)) fw.toFloat() else 0f
            val d = Theme.dp(1f)
            val w = fw.toFloat()
            val h = fh.toFloat()
            val left = barInsets.left.toFloat()
            val top = barInsets.top.toFloat()
            val right = w - barInsets.right
            val bottom = h - barInsets.bottom
            if (!landscape) {
                val tabH = 64 * d
                place(tabs, 0f, bottom - tabH, w, h, m)
                val contentBottom = bottom - tabH
                // screens on top of the camera layout
                for (v in screens())
                    place(v, 0f, top, w, contentBottom, m)

                var y = top
                val tcH = 60 * d
                place(timecode, left, y, right, y + tcH, m)
                place(battery, left + 12 * d, y + 18 * d, left + 120 * d, y + 42 * d, m)
                y += tcH
                val statusH = 84 * d
                val readH = 58 * d
                val toolH = 52 * d
                val panelH = 124 * d
                val storH = 58 * d
                val avail = contentBottom - y - (statusH + readH + toolH + panelH + 12 * d)
                if (clipVertical()) {
                    layoutUprightVertical(left, top, right, contentBottom, d, m)
                    return
                }
                run {
                    var pvH = minOf((right - left) * 9f / 16f, avail - storH - 16 * d)
                    if (pvH < 120 * d)
                        pvH = maxOf(100 * d, avail)
                    place(previewHost, left, y, right, y + pvH, m)
                    y += pvH
                }
                val sideW = (right - left) * 0.27f
                place(histogram, left + 8 * d, y + 10 * d, left + 8 * d + sideW, y + statusH - 10 * d, m)
                place(meters, right - 8 * d - sideW, y + 10 * d, right - 8 * d, y + statusH - 10 * d, m)
                val rb = 70 * d
                place(record, (left + right) / 2 - rb / 2, y + (statusH - rb) / 2, (left + right) / 2 + rb / 2, y + (statusH + rb) / 2, m)
                y += statusH
                place(readouts, left + 4 * d, y, right - 4 * d, y + readH, m)
                place(readoutsRight, 0f, 0f, 0f, 0f, m)
                y += readH
                place(tools, left + 16 * d, y, right - 16 * d, y + toolH, m)
                y += toolH + 6 * d
                place(panel.view(), left, y, right, y + panelH, m)
                y += panelH
                val sw = minOf(220 * d, (right - left) * 0.6f)
                val sy = maxOf(y + 6 * d, (y + contentBottom) / 2 - storH / 2)
                if (sy + storH > contentBottom - 4 * d)
                    place(storage, 0f, 0f, 0f, 0f, m)
                else
                    place(storage, (w - sw) / 2, sy, (w + sw) / 2, sy + storH, m)
                place(resBadge, 0f, 0f, 0f, 0f, m)
                placeWrap(toast, w / 2f, top + tcH + 12 * d, m)
            } else {
                val railW = 78 * d
                val colW = 84 * d
                place(tabs, right - railW, 0f, w, h, m)
                val railLeft = right - railW
                for (v in screens())
                    place(v, left, top, railLeft, bottom, m)
                val colL = railLeft - colW
                // control column: tools above and below the record button
                place(tools, colL, top + 8 * d, railLeft, bottom - 8 * d, m)
                // the record button sits in the two middle slots of ten, never larger than they are
                val rb = landscapeRecordSize(bottom - top - 16 * d, d)
                val midY = (top + bottom) / 2
                place(record, colL + (colW - rb) / 2, midY - rb / 2, colL + (colW + rb) / 2, midY + rb / 2, m)
                // the preview fills the rest, 16:9 centred
                val pw = colL - 4 * d - left
                val ph = bottom - top
                val shape = if (clipVertical()) 9f / 16f else 16f / 9f   // the clip's shape
                var vw = minOf(pw, ph * shape)
                var vh = vw / shape
                var vl = left + (pw - vw) / 2
                var vt = top + (ph - vh) / 2
                place(previewHost, vl, vt, vl + vw, vt + vh, m)
                if (clipVertical()) {
                    // a tall picture: the readouts and meters use the whole area beside it
                    vl = left
                    vt = top
                    vw = pw
                    vh = ph
                }
                // overlays on the picture
                val topH = 52 * d
                val tcW = minOf(250 * d, vw * 0.30f)
                val cx = vl + vw / 2
                place(timecode, cx - tcW / 2, vt + 2 * d, cx + tcW / 2, vt + topH, m)
                val leftW = (vw - tcW) / 2 - 6 * d
                place(readouts, vl + 4 * d, vt + 2 * d, vl + 4 * d + leftW, vt + topH, m)
                val badgeW = 44 * d
                place(readoutsRight, cx + tcW / 2 + 4 * d, vt + 2 * d, vl + vw - badgeW - 6 * d, vt + topH, m)
                placeWrap(resBadge, vl + vw - badgeW / 2 - 4 * d, vt + 14 * d, m)
                place(battery, vl + 8 * d, vt + topH, vl + 120 * d, vt + topH + 22 * d, m)
                val botH = 58 * d
                val sideW = minOf(170 * d, vw * 0.24f)
                place(histogram, vl + 6 * d, vt + vh - botH - 4 * d, vl + 6 * d + sideW, vt + vh - 4 * d, m)
                place(meters, vl + vw - 6 * d - sideW, vt + vh - botH - 4 * d, vl + vw - 6 * d, vt + vh - 4 * d, m)
                val sw = minOf(190 * d, vw * 0.26f)
                place(storage, cx - sw / 2, vt + vh - botH - 4 * d, cx + sw / 2, vt + vh - 4 * d, m)
                // pickers: a column along the picture's right edge, between the readouts and meters
                val panelW = minOf(176 * d, vw * 0.3f)
                place(panel.view(), vl + vw - panelW - 4 * d, vt + topH + 6 * d, vl + vw - 4 * d, vt + vh - botH - 10 * d, m)
                placeWrap(toast, cx, vt + topH + 8 * d, m)
            }
            onboarding?.let { place(it.view(), 0f, 0f, w, h, m) }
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
        const val TAB_CAMERA = 0
        const val TAB_MEDIA = 1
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
        fun landscapeRecordSlots() = TOOL_ORDER_LANDSCAPE.count { it < 0 }

        const val T_SLATE = 0
        const val T_ZOOM = 1
        const val T_STAB = 2
        const val T_EV = 3
        const val T_FOCUS = 4
        const val T_TOOLS = 5
        const val T_LUT = 6
        const val T_STILL = 7
        private val TOOL_ICONS = intArrayOf(Icons.SLATE, Icons.ZOOM, Icons.STAB, Icons.EXPOSURE, Icons.FOCUS, Icons.TOOLS, Icons.LUT, Icons.STILL)
        private val TOOL_NAMES = arrayOf("Slate", "Zoom", "Stabilisation", "Exposure", "Focus", "Monitoring tools", "LUT", "Still")
        private val TOOL_ORDER = intArrayOf(T_SLATE, T_ZOOM, T_STAB, T_EV, T_FOCUS, T_TOOLS, T_LUT, T_STILL)
        /** In landscape the tool column runs top to bottom with the record button in the middle
         *  (slot 3 is left empty for it; -1). */
        // the record button takes the two middle slots, so it never covers the tools beside it
        // (the real-phone run: they overlapped on a 1080x2340 screen)
        private val TOOL_ORDER_LANDSCAPE = intArrayOf(T_TOOLS, T_FOCUS, T_EV, T_LUT, -1, -1, T_STILL, T_STAB, T_ZOOM, T_SLATE)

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
            ClipRecorder.testMaxBytes = 0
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
            else -> MediaRecorder.AudioSource.CAMCORDER
        }
    }
}
