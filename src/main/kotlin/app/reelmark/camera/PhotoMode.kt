package app.reelmark.camera

import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.SystemClock
import android.util.Log
import app.reelmark.camera.rec.FramePipeline
import net.sourceforge.opencamera.cameracontroller.RawImage
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger

/** The Photo mode (#273): what the shutter does in each drive, the self-timer, interval pictures
 *  and long exposures, and saving what the camera's still and RAW streams deliver (the engine's
 *  photo mode: full-size pictures, not frames of the video stream). Long exposures are the one
 *  exception: they stack the video stream's frames on the GPU, live (PhotoRules.LongKind). */
internal class PhotoMode(private val a: CineActivity) {
    enum class State { IDLE, COUNTDOWN, CAPTURING, INTERVAL, STACKING, SAVING }

    var state = State.IDLE
        private set
    /** When the self-timer fires (uptime ms). */
    var countdownEnd = 0L
        private set
    /** Interval pictures taken in this run. */
    var intervalTaken = 0
        private set
    private var intervalCapturing = false
    private var stackStart = 0L
    private var pressUptime = 0L
    private var name = ""
    private var aeLockBefore = false
    /** Pictures saved and failed since start, and the last ones' names (the photo test). */
    @Volatile var saved = 0
        private set
    @Volatile var failed = 0
        private set
    val savedFiles = java.util.Collections.synchronizedList(ArrayList<String>())
    /** Press to capture start and to the first picture, last time (ms; -1 unknown). */
    @Volatile var lastPressToCapture = -1L
    @Volatile var lastPressToPicture = -1L
    /** When the shutter took the next press again, after this press (1.3.1, #495); -1 not yet. */
    @Volatile var lastPressToReady = -1L
    /** Debug (1.3.1, #495): the photo test's presses, each as soon as the shutter takes one again. */
    var testPresses = 1
    private val pending = AtomicInteger(0)

    val on get() = ModeSettings.current() == ModeSettings.Mode.PHOTO
    fun drive() = PhotoRules.Drive.of(Prefs.str(Prefs.PHOTO_DRIVE))
    /** The format chosen in the panel or Settings. */
    fun chosenFormat() = PhotoRules.Format.of(Prefs.str(Prefs.PHOTO_FORMAT))

    /** What a press really saves on this lens and drive (#329, #330). */
    fun effective(): RawRules.Effective {
        val caps = a.currentLens?.caps
        val count = when (drive()) {
            PhotoRules.Drive.BURST -> Prefs.integer(Prefs.BURST_N)
            PhotoRules.Drive.BRACKET, PhotoRules.Drive.HDR -> bracketCount()
            else -> 1
        }
        return RawRules.effectiveFormat(chosenFormat(), caps?.raw == true && !noRawForTest, drive(), count, rawCap())
    }

    /** Debug builds' test hook (no_raw): the lens counts as giving no RAW (#330; every emulator lens has RAW). */
    @Volatile var noRawForTest = false

    /** The RAW reader's size for the lens in use (#329). */
    fun maxRawImages(): Int = RawRules.maxRawImages(rawPixels())

    private fun rawPixels(): Long = a.currentLens?.caps?.rawSizes?.maxOfOrNull { it[0].toLong() * it[1] } ?: 0L

    /** The RAW frames a press may count on now: the reader's size, capped by the free Java heap,
     *  where the copies live (#367). */
    fun rawCap(): Int {
        val rt = Runtime.getRuntime()
        val frames = RawRules.heapFrames(rt.maxMemory(), rt.totalMemory() - rt.freeMemory(), rawPixels() * 2)
        return RawRules.rawCap(maxRawImages(), rawHeld.get(), frames)
    }

    fun format() = effective().format

    /** The last note said about the saved format, so it is said once until it changes. */
    private var formatNote: String? = null
    fun aspect(): PhotoRules.Aspect {
        val a = PhotoRules.Aspect.of(Prefs.str(Prefs.PHOTO_ASPECT))
        // the custom shape's ratio as typed (1.3.1, #494)
        if (a == PhotoRules.Aspect.CUSTOM) PhotoRules.customRatio = AspectRules.parse(Prefs.str(Prefs.PHOTO_CUSTOM_RATIO)) ?: 1.25
        return a
    }
    fun longKind() = PhotoRules.LongKind.of(Prefs.str(Prefs.LONG_KIND))

    /** The engine runs a video session (frames reach the pipeline): in Video, and for a long
     *  exposure, which stacks those frames. */
    fun wantsVideoSession() = !on || drive() == PhotoRules.Drive.LONG

    /** Busy with something a mode, lens or drive change must not cut into. */
    val busy get() = state != State.IDLE || pending.get() > 0

    /** The camera is taking pictures for a press now (#364): a countdown, a capture, an interval
     *  run or a stack; pictures still being saved or fused in the background don't count. */
    val capturing get() = capturingIn(state)

    /** The bracket's frame count (bracketing or HDR). */
    fun bracketCount() = if (drive() == PhotoRules.Drive.HDR) Prefs.integer(Prefs.HDR_N).coerceIn(3, 6)
    else Prefs.integer(Prefs.BRACKET_N).coerceIn(3, 7)

    /** EV between bracket frames: the setting for bracketing; HDR spreads 4 EV over its frames. */
    fun bracketStep(): Double = if (drive() == PhotoRules.Drive.HDR) (if (bracketCount() <= 4) 2.0 else 1.3)
    else Prefs.str(Prefs.BRACKET_STEP).toDoubleOrNull() ?: 1.0

    /** What a press does now, for the button's TalkBack name. */
    fun describe(): String = PhotoRules.describe(drive(), format(), Prefs.integer(Prefs.PHOTO_TIMER),
            when (drive()) {
                PhotoRules.Drive.BURST -> Prefs.integer(Prefs.BURST_N)
                PhotoRules.Drive.BRACKET, PhotoRules.Drive.HDR -> bracketCount()
                PhotoRules.Drive.INTERVAL -> Prefs.integer(Prefs.INTERVAL_N)
                else -> 1
            })

    /** The countdown or progress shown on the picture, or null. */
    fun banner(now: Long = SystemClock.uptimeMillis()): String? = if (holdActive) "$holdTaken" else when (state) {
        State.COUNTDOWN -> PhotoRules.countdownText(countdownEnd - now)
        State.INTERVAL -> "${intervalTaken}" + (Prefs.integer(Prefs.INTERVAL_N).takeIf { it > 0 }?.let { "/$it" } ?: "")
        State.STACKING -> "%.1fs".format(java.util.Locale.US, (now - stackStart) / 1000.0)
        else -> null
    }

    // ------------------------------------------------------------------------------------------
    // the shutter

    /** The shutter button (or a volume key): starts, or stops what is running. */
    fun shutter() {
        when (state) {
            State.COUNTDOWN -> {
                cancel("Self-timer cancelled")
                return
            }
            State.INTERVAL -> {
                cancel("Interval pictures stopped after $intervalTaken")
                return
            }
            State.STACKING -> {
                finishStack()
                return
            }
            State.CAPTURING, State.SAVING -> return   // the last press is still being taken
            State.IDLE -> Unit
        }
        if (a.preview.cameraController == null || a.preview.isOpeningCamera) {
            a.showToast("The camera is still starting; try again in a moment")
            return
        }
        if (!Stills.queueAccepts(pending.get())) {
            a.showToast("Still saving the last pictures")
            return
        }
        // the RAW frames still to be written count too (#355)
        if (!RawRules.pressFits(rawHeld.get(), rawPerPress(), rawCap())) {
            Log.i(TAG, "press refused: ${rawHeld.get()} RAW frames still to be written, ${rawPerPress()} more wouldn't fit (#355)")
            a.showToast("Still writing RAW pictures: press again in a moment")
            return
        }
        val t = Prefs.integer(Prefs.PHOTO_TIMER)
        if (t > 0) {
            state = State.COUNTDOWN
            countdownEnd = SystemClock.uptimeMillis() + t * 1000L
            a.ui.post(tick)
            a.refreshShutter()
            return
        }
        fire()
    }

    private val tick = object : Runnable {
        override fun run() {
            if (state != State.COUNTDOWN) return
            val left = countdownEnd - SystemClock.uptimeMillis()
            if (left <= 0) {
                fire()
                return
            }
            a.refreshShutter()
            a.ui.postDelayed(this, minOf(250L, left))
        }
    }

    /** Stops a countdown, interval run or stack (no picture from it). */
    fun cancel(message: String? = null) {
        a.ui.removeCallbacks(tick)
        a.ui.removeCallbacks(nextInterval)
        a.ui.removeCallbacks(stackTimeUp)
        if (state == State.STACKING) {
            a.pipelineOrNull()?.stopStack()
            a.colour.showStack(false)
            restoreAeLock()
        }
        if (state == State.COUNTDOWN || state == State.INTERVAL || state == State.STACKING) state = State.IDLE
        intervalCapturing = false
        message?.let { a.showToast(it) }
        a.refreshShutter()
    }

    private fun fire() {
        when (drive()) {
            PhotoRules.Drive.LONG -> startStack()
            PhotoRules.Drive.INTERVAL -> {
                state = State.INTERVAL
                intervalTaken = 0
                takeOne()
            }
            else -> {
                state = State.CAPTURING
                takeOne()
            }
        }
        a.refreshShutter()
    }

    /** Takes a picture (or starts the camera's continuous burst); false when there is no camera to ask. */
    private fun takeOne(continuous: Boolean = false): Boolean {
        if (a.preview.cameraController == null) {
            state = State.IDLE
            return false
        }
        name = hold.name ?: CineAppInterface.clipName()
        pressUptime = SystemClock.uptimeMillis()
        lastPressToCapture = -1
        lastPressToPicture = -1
        lastPressToReady = -1
        intervalCapturing = true
        val eff = effective()
        if (eff.note != formatNote) {
            formatNote = eff.note
            eff.note?.let { a.showToast(it); Log.i(TAG, "photo: $it") }
        }
        // the zoom and aspect of this press, for its saves (1.3.3, #515: they were read when each save ran), and its
        // format and drive (1.3.4, #520: read when its pictures came)
        val sh = PhotoRules.PressShape.now(aspect(), eff.format, drive())
        presses.press(sh)
        Log.i(TAG, "photo: ${sh.drive.title}, ${eff.format.title}" + (if (eff.format != chosenFormat()) " (${chosenFormat().title} chosen)" else "") +
                ", ${sh.aspect.title}" + (if (sh.zoom > 1.001f) String.format(java.util.Locale.US, ", zoom %.1fx", sh.zoom) else ""))
        a.preview.takePicturePressed(false, continuous)
        return true
    }

    /** The press whose pictures are coming: its zoom, aspect, format and drive (1.3.3, #515; 1.3.4, #520). */
    private val presses = PhotoRules.PressMemory()

    /** The shape of the press whose pictures are coming: taken at the press (now only for a picture with no press). */
    private fun shapeNow(): PhotoRules.PressShape = presses.current { PhotoRules.PressShape.now(aspect(), format(), drive()) }

    private val nextInterval = Runnable {
        if (state == State.INTERVAL) takeOne()
    }

    // ------------------------------------------------------------------------------------------
    // the engine's callbacks (its camera thread)

    fun onCaptureStarted() {
        if (lastPressToCapture < 0) lastPressToCapture = SystemClock.uptimeMillis() - pressUptime
    }

    private fun gotPicture() {
        if (lastPressToPicture < 0) {
            lastPressToPicture = SystemClock.uptimeMillis() - pressUptime
            Log.i(TAG, "shutter: press to capture $lastPressToCapture ms, to the picture $lastPressToPicture ms")
        }
    }

    /** One JPEG from the camera. */
    fun onJpeg(data: ByteArray) {
        // the refused burst's picture (1.4.6, #584, #585): not saved as an ordinary photo, and the camera's burst stopped
        // again (it may have started after the refusal, once a precapture or focus was done)
        if (refusal.latePicture(SystemClock.uptimeMillis())) {
            a.preview.cameraController?.stopContinuousBurst()
            Log.i(TAG, "burst held: a picture after the refusal not kept; the camera's burst stopped again (#584)")
            return
        }
        gotPicture()
        val sh = shapeNow()
        var burstName: String? = null
        if (holdBurstOn) {
            // the continuous burst's pictures counted and named as they come (1.4.3, #557)
            val max = Prefs.integer(Prefs.HOLD_MAX).coerceAtLeast(1)
            if (holdTaken >= max) {
                Log.i(TAG, "burst held: a picture over the most ($max) not kept (#557)")
                stopHoldBurst()
                return
            }
            holdTaken++
            val now = SystemClock.uptimeMillis()
            if (holdArrived++ == 0) holdFirstMs = now
            holdArriveMs = now
            burstName = hold.next(holdBase, holdTaken)
            a.ui.post { a.refreshShutter() }   // the count on the shutter goes up with each picture (1.4.9, #601)
            if (holdTaken >= max) stopHoldBurst()
        }
        val f = PhotoRules.jpegFormat(sh, hold.burstPicture, holdFmt)
        if (!f.processed) return   // RAW only: the engine's JPEG is not kept
        val n = burstName ?: nameNow()
        save("${f.title}") { PhotoSaver.saveProcessed(a, data, n, f, sh.aspect, quality(), sh.zoom) }
    }

    /** A burst or bracket of JPEGs. */
    fun onBurst(images: List<ByteArray>) {
        gotPicture()
        val sh = shapeNow()
        val f = sh.format
        val n = nameNow()
        val asp = sh.aspect
        if (sh.drive == PhotoRules.Drive.HDR) {
            val keep = Prefs.bool(Prefs.HDR_KEEP)
            save("HDR") {
                if (keep) images.forEachIndexed { i, j -> PhotoSaver.saveProcessed(a, j, "${n}_EV${i + 1}", PhotoRules.Format.JPEG, asp, quality(), sh.zoom) }
                val fused = PhotoSaver.fuseHdr(images, asp, sh.zoom)
                val still = f.still ?: app.reelmark.camera.rec.Formats.Still.JPEG
                fused?.let { PhotoSaver.saveBitmap(a, it, "${n}_HDR", still, quality()) }
            }
            return
        }
        if (!f.processed) return
        images.forEachIndexed { i, j ->
            save("${f.title} ${i + 1}/${images.size}") { PhotoSaver.saveProcessed(a, j, frameName(n, i + 1, sh.drive), f, asp, quality(), sh.zoom) }
        }
    }

    /** One RAW frame. */
    fun onRaw(raw: RawImage) {
        gotPicture()
        val n = nameNow()
        val asp = shapeNow().aspect
        // copied out and the camera's Image closed at once (#354); counted until written (#355);
        // a copy the memory can't take is closed and counted as failed, never a crash (#367)
        val f = RawRules.copyEach(listOf(raw), { PhotoSaver.RawFrame.of(it) }, { it.close() }, ::copyFailed).firstOrNull() ?: return
        rawHeld.incrementAndGet()
        save("DNG") { try { PhotoSaver.saveDng(a, f, n, asp) } finally { rawHeld.decrementAndGet() } }
    }

    /** RAW frames that couldn't be copied out (#367): counted as failed, said once. */
    private fun copyFailed(t: Throwable, n: Int) {
        Log.w(TAG, "$n RAW frame(s) not kept: $t (#367)")
        failed += n
        a.ui.post { a.showToast("Not enough memory for $n RAW picture(s): they weren't kept") }
    }

    /** RAW frames copied out and not yet written (#355). */
    private val rawHeld = AtomicInteger(0)

    /** The RAW frames one press takes now (0 when it takes no RAW). */
    private fun rawPerPress(): Int {
        val eff = effective()
        if (!eff.format.raw) return 0
        return when (drive()) {
            PhotoRules.Drive.BURST -> Prefs.integer(Prefs.BURST_N)
            PhotoRules.Drive.BRACKET -> bracketCount()
            else -> 1
        }
    }

    /** A burst or bracket of RAW frames. */
    fun onRawBurst(raws: List<RawImage>) {
        val n = nameNow()
        val sh = shapeNow()
        val asp = sh.aspect
        if (sh.drive == PhotoRules.Drive.HDR && sh.format.processed) {
            raws.forEach { it.close() }   // the HDR is made from the JPEGs; no RAW is kept
            return
        }
        // all copied out and the camera's Images closed before any is written (#354), one at a
        // time: if the memory runs out the rest are closed and counted as failed (#367)
        val frames = RawRules.copyEach(raws, { PhotoSaver.RawFrame.of(it) }, { it.close() }, ::copyFailed)
        rawHeld.addAndGet(frames.size)
        frames.forEachIndexed { i, f ->
            save("DNG ${i + 1}/${frames.size}") { try { PhotoSaver.saveDng(a, f, frameName(n, i + 1, sh.drive), asp) } finally { rawHeld.decrementAndGet() } }
        }
    }

    /** Every callback of one press has come (the engine's onPictureCompleted). */
    fun onCompleted() = a.ui.post {
        // the refused burst's completion frees the shutter, and touches nothing else (1.4.6, #585: it could end a new press)
        if (refusal.completion(SystemClock.uptimeMillis())) {
            a.ui.removeCallbacks(refusalTimeout)
            if (state == State.CAPTURING) state = State.IDLE
            presses.done()
            Log.i(TAG, "burst held: the refused burst's last capture is in; the shutter is free again (#585)")
            a.refreshShutter()
            return@post
        }
        intervalCapturing = false
        if (state == State.INTERVAL) {
            intervalTaken++
            if (PhotoRules.intervalGoesOn(intervalTaken, Prefs.integer(Prefs.INTERVAL_N))) {
                val wait = maxOf(0L, Prefs.integer(Prefs.INTERVAL_S) * 1000L - (SystemClock.uptimeMillis() - pressUptime))
                a.ui.postDelayed(nextInterval, wait)
            } else {
                state = State.IDLE
                a.showToast("Interval pictures done: $intervalTaken")
            }
        } else if (state == State.CAPTURING) {
            state = State.IDLE
            noteReady()
        }
        hold.pictureDone()   // a released burst's last picture is in (#509)
        presses.done()   // the press's pictures are all in (1.3.4, #520)
        if (holdBurstOn) {
            holdBurstOn = false
            reportHoldBurst()
        }
        a.refreshShutter()
    }

    /** The continuous burst's pictures are all in: how many and the rate reached (1.4.3, #557). */
    private fun reportHoldBurst() {
        lastHoldRate = PhotoRules.reachedRate(holdArrived, holdFirstMs, holdArriveMs)
        val set = Prefs.integer(Prefs.HOLD_RATE)
        Log.i(TAG, String.format(java.util.Locale.US, "burst held: %d pictures; the camera's burst %d at %.1f a second (set %d) (#557)",
                holdTaken, holdArrived, lastHoldRate, set))
        a.showToast(if (lastHoldRate > 0) String.format(java.util.Locale.US, "Burst: %d pictures, %.1f a second", holdTaken, lastHoldRate)
                    else "Burst: $holdTaken pictures")
    }

    /** Ends the camera's continuous burst (its last capture still comes), and the hold with it. */
    private fun stopHoldBurst() {
        a.preview.cameraController?.stopContinuousBurst()
        if (hold.active) a.ui.post { holdStop() }
    }

    /** Whether the photo thread has too many held-burst pictures to save for [more] (#557). */
    fun holdQueueFull(more: Int) = holdBurstOn && !PhotoRules.holdQueueAccepts(pending.get(), more)

    /** A drive's picture [i] of the press named [n]: a burst's as one tile in Media (#496), a bracket's as before. */
    private fun frameName(n: String, i: Int, drive: PhotoRules.Drive): String = if (drive == PhotoRules.Drive.BURST) PhotoRules.burstName(n, i) else "${n}_$i"

    // ---- holding the shutter (1.3.1, #496) ----

    /** A held burst runs: how many it has taken, its name, when it began and when it took its last. */
    private val hold = PhotoRules.HoldNames()
    val holdActive: Boolean get() = hold.active
    @Volatile var holdTaken = 0
        private set
    private var holdBase = ""
    private var holdStartMs = 0L
    private var holdLastMs = 0L

    /** The held burst's format, taken when it began (1.3.4, #520). */
    @Volatile private var holdFmt = PhotoRules.Format.JPEG

    /** The held burst runs as the camera's continuous burst (1.4.3, #557: one press after another reached about 3 a
     *  second): chosen when the hold begins; on while the burst runs, until its last picture is in. */
    @Volatile private var holdContinuous = false
    @Volatile private var holdBurstOn = false
    @Volatile private var holdArrived = 0
    @Volatile private var holdFirstMs = 0L
    @Volatile private var holdArriveMs = 0L
    /** The rate the last continuous burst reached, pictures a second (the photo test reports it). */
    @Volatile var lastHoldRate = 0.0
        private set

    /** Debug (1.3.1, #496): the photo test holds the shutter this long (0: a press). */
    var testHoldBurstMs = 0L

    /** The format of a held burst's processed pictures: the photo format, or the faster one chosen. */
    private fun holdFormat(): PhotoRules.Format {
        val f = format()
        val h = PhotoRules.HoldFormat.of(Prefs.str(Prefs.HOLD_FORMAT)).format ?: return f
        return if (f.raw && f.still == null) f else h   // RAW alone stays RAW (its DNGs, paced by the RAW rules)
    }

    /** The shutter is held (after its first picture): what holding does. A burst takes its pictures as one group,
     *  each as soon as the shutter is free and at most the rate chosen, until released or the most is reached. */
    fun holdStart() {
        when (PhotoRules.HoldAction.of(Prefs.str(Prefs.SHUTTER_HOLD))) {
            PhotoRules.HoldAction.NOTHING -> return
            PhotoRules.HoldAction.LOCK -> {
                a.lockAeAfMiddle()
                return
            }
            PhotoRules.HoldAction.BURST -> Unit
        }
        if (drive() != PhotoRules.Drive.SINGLE || holdActive) return   // the other drives take their own pictures
        holdBase = name.ifEmpty { CineAppInterface.clipName() }
        holdFmt = holdFormat()   // chosen when the hold begins, as a press's format is (1.3.4, #520)
        hold.start()
        holdTaken = 1   // the press's own picture is the burst's first
        holdStartMs = pressUptime
        holdLastMs = pressUptime
        holdContinuous = PhotoRules.continuousBurst(holdFmt.raw || format().raw, drive() == PhotoRules.Drive.SINGLE)
        holdArrived = 0
        lastHoldRate = 0.0
        Log.i(TAG, "burst held: up to ${Prefs.integer(Prefs.HOLD_MAX)} pictures at up to ${Prefs.integer(Prefs.HOLD_RATE)} a second, " +
                "${holdFmt.title} (#496)")
        a.refreshShutter()
        a.ui.post(holdTick)
    }

    /** The shutter is released: the burst ends. */
    fun holdStop() {
        if (!holdActive) return
        if (holdBurstOn) a.preview.cameraController?.stopContinuousBurst()   // its last capture still comes (#557)
        hold.release(inFlight = state != State.IDLE)   // a picture being taken stays the burst's (#509)
        a.ui.removeCallbacks(holdTick)
        val ms = SystemClock.uptimeMillis() - holdStartMs
        val rate = PhotoRules.burstRate(holdTaken, ms)
        Log.i(TAG, String.format(java.util.Locale.US, "burst held: %d pictures in %d ms (%.1f a second) (#496)", holdTaken, ms, rate))
        // a continuous burst says its count and rate when its last picture is in (#557)
        if (!holdBurstOn) {
            lastHoldRate = rate
            a.showToast(String.format(java.util.Locale.US, "Burst: %d pictures, %.1f a second", holdTaken, rate))
        }
        a.refreshShutter()
    }

    private val holdTick = object : Runnable {
        override fun run() {
            if (!holdActive) return
            val max = Prefs.integer(Prefs.HOLD_MAX).coerceAtLeast(1)
            if (holdTaken >= max) {
                holdStop()
                return
            }
            if (holdContinuous) {
                // the camera's continuous burst, once the press's own picture is in (1.4.3, #557)
                if (!holdBurstOn && state == State.IDLE && Stills.queueAccepts(pending.get())) startHoldBurst()
                if (!holdBurstOn) a.ui.postDelayed(this, 10)
                return
            }
            val now = SystemClock.uptimeMillis()
            val rawFits = !format().raw || RawRules.pressFits(rawHeld.get(), 1, rawCap())
            if (PhotoRules.holdShotDue(true, holdTaken, max, state == State.IDLE && Stills.queueAccepts(pending.get()), rawFits,
                            now - holdLastMs, Prefs.integer(Prefs.HOLD_RATE))) {
                holdTaken++
                holdLastMs = now
                // the first picture was named by its press: the burst's names follow it
                hold.next(holdBase, holdTaken)
                state = State.CAPTURING
                takeOne()
                a.refreshShutter()
            }
            a.ui.postDelayed(this, 10)
        }
    }

    /** Starts the camera's continuous burst at the held burst's rate (1.4.3, #557): the camera repeats its capture every
     *  1/rate s into the JPEG reader; each picture is saved on the photo thread as it comes. */
    private fun startHoldBurst() {
        val ms = PhotoRules.burstIntervalMs(Prefs.integer(Prefs.HOLD_RATE))
        net.sourceforge.opencamera.cameracontroller.CameraController2.reelmark_continuous_burst_ms = ms
        holdBurstOn = true
        hold.next(holdBase, holdTaken + 1)
        state = State.CAPTURING
        Log.i(TAG, "burst held: the camera's continuous burst, a capture every $ms ms (#557)")
        holdBurstAskedMs = SystemClock.uptimeMillis()
        // the press begins: no stop asked yet (1.4.9, #596: before Preview's autofocus, so a release during it still counts)
        (a.preview.cameraController as? net.sourceforge.opencamera.cameracontroller.CameraController2)?.reelmarkBeginBurstPress()
        if (!takeOne(continuous = true)) refuseHoldBurst("no camera")
        else a.ui.postDelayed(burstStartCheck, 100)
        a.refreshShutter()
    }

    @Volatile private var holdBurstAskedMs = 0L

    /** The exposure time now (ms; 0 unknown): the last capture result's, else the manual one (1.4.5, #575). */
    private fun exposureMs(): Long {
        val cc = a.preview.cameraController ?: return 0L
        val ns = if (cc.captureResultHasExposureTime()) cc.captureResultExposureTime() else cc.exposureTime
        return (ns / 1_000_000L).coerceAtLeast(0L)
    }

    /** Watches the continuous burst's start (1.4.4, #571): a start the camera turned away brings no picture and no
     *  completion, which left the shutter busy and counted the next picture as the burst's. */
    private val burstStartCheck = object : Runnable {
        override fun run() {
            if (!holdBurstOn || holdArrived > 0) return
            if (PhotoRules.burstRefused(holdBurstOn, holdArrived, a.preview.isTakingPhoto, SystemClock.uptimeMillis() - holdBurstAskedMs, exposureMs()))
                refuseHoldBurst("the camera didn't start it")
            else a.ui.postDelayed(this, 100)
        }
    }

    /** The continuous burst didn't start: the burst ends and the shutter is free again. */
    private fun refuseHoldBurst(why: String) {
        // in PhotoRules' order (1.4.6, #587): the camera's burst stopped before the flag is cleared (#575), then the shutter
        // kept busy until the camera's last capture is in (#585), then the hold ended
        PhotoRules.runRefusal(object : PhotoRules.RefuseOps {
            override fun stopCameraBurst() {
                a.preview.cameraController?.stopContinuousBurst()
            }

            override fun clearBurstFlag() {
                holdBurstOn = false
                a.ui.removeCallbacks(burstStartCheck)
            }

            override fun waitForLastCapture() {
                val limit = PhotoRules.burstStartLimitMs(exposureMs())
                refusal.refused(SystemClock.uptimeMillis(), limit)
                state = State.CAPTURING   // busy: no new press until the camera's last capture is in
                a.ui.removeCallbacks(refusalTimeout)
                a.ui.postDelayed(refusalTimeout, limit)
            }

            override fun freeShutter() {
                if (state == State.CAPTURING) state = State.IDLE
                presses.done()
            }

            override fun endHold() {
                endHold("the continuous burst was refused: $why (#571)")
                a.showToast("The burst couldn't start")
                a.refreshShutter()
            }
        }, cameraBusy())   // (1.4.7, #591: a last capture to wait for only when the camera is busy)
    }

    /** Whether the camera is taking a picture or running its burst (1.4.7, #591). */
    private fun cameraBusy(): Boolean {
        val cc = a.preview.cameraController ?: return false
        return a.preview.isTakingPhoto || cc.isContinuousBurstInProgress || cc.isCapturingBurst
    }

    /** The refused burst's last capture and its completion (1.4.6, #584, #585). */
    private val refusal = PhotoRules.RefusalGate()

    /** No completion came for the refused burst in time: the shutter is free again. */
    private val refusalTimeout = Runnable {
        if (refusal.timedOut(SystemClock.uptimeMillis())) {
            Log.i(TAG, "burst held: no completion after the refusal; the shutter is free again (#585)")
            if (state == State.CAPTURING) state = State.IDLE
            presses.done()
            a.refreshShutter()
        }
    }

    /** The shutter takes a press again (1.3.1, #495): when, after the press. */
    private fun noteReady() {
        if (lastPressToReady >= 0) return
        lastPressToReady = SystemClock.uptimeMillis() - pressUptime
        Log.i(TAG, "shutter: ready again $lastPressToReady ms after the press (#495)")
    }

    /** The camera closed while a press was being taken (1.1.8, #469: Power, Home or the screen
     *  going off during a long exposure, burst or bracket, or Settings reopening the camera): no
     *  completion or error comes for it, so the press ends here; pictures already in hand are still
     *  saved. Without it the shutter stayed dead until the app was killed. */
    fun onCameraClosed() = a.ui.post {
        // a refusal's wait ends with the camera (1.4.7, #592)
        refusal.cancel()
        a.ui.removeCallbacks(refusalTimeout)
        endHold("the camera closed")
        presses.done()   // no picture of the press comes now (1.3.4, #520)
        val before = state
        val pl = a.pipelineOrNull()
        val plan = closePlan(before, if (pl != null) pl.stackFrames else 0, Prefs.bool(Prefs.AE_LOCK), aeLockBefore, intervalTaken)
        if (plan.state == before) return@post
        a.ui.removeCallbacks(tick)
        a.ui.removeCallbacks(nextInterval)
        a.ui.removeCallbacks(stackTimeUp)
        intervalCapturing = false
        // a long exposure's AE lock goes back as it was before the stack (1.1.8 left it on for good, #473)
        if (plan.aeLock != Prefs.bool(Prefs.AE_LOCK)) {
            Prefs.put(Prefs.AE_LOCK, plan.aeLock)
            a.applyRequestKeys()
        }
        Log.w(TAG, "photo: the camera closed during the press (${before.name}); ${plan.message}; AE lock ${if (plan.aeLock) "on" else "off"} (#469, #473)")
        a.showToast(plan.message)
        if (plan.saveStack && pl != null) {
            // the frames stacked so far are the picture: saved as a shorter long exposure (#473)
            finishStack()
            return@post
        }
        if (before == State.STACKING) {
            pl?.stopStack()
            a.colour.showStack(false)
        }
        state = plan.state
        a.refreshShutter()
    }

    fun onError() = a.ui.post {
        // a refusal's wait ends with the error (1.4.7, #592)
        refusal.cancel()
        a.ui.removeCallbacks(refusalTimeout)
        Log.w(TAG, "photo: the camera didn't take the picture")
        a.showToast("The picture wasn't taken")
        if (state == State.CAPTURING || state == State.INTERVAL) state = State.IDLE
        endHold("a picture failed")
        presses.done()   // (1.3.4, #520)
    }

    /** A held burst ends on an error or the camera closing (1.3.3, #514): the next press is an ordinary one, and the
     *  shutter is redrawn on every path (1.3.4, #519). */
    private fun endHold(why: String) {
        if (holdBurstOn) {
            holdBurstOn = false
            a.preview.cameraController?.stopContinuousBurst()
        }
        if (PhotoRules.endHold(hold, { a.ui.removeCallbacks(holdTick) }, { a.refreshShutter() }))
            Log.i(TAG, "burst held: ended after $holdTaken pictures: $why (#514)")
    }

    private fun nameNow() = name.ifEmpty { CineAppInterface.clipName() }

    private fun quality() = Prefs.integer(Prefs.JPEG_QUALITY).coerceIn(50, 100)

    /** Saves on the photo thread, one after another; counts and says what happened. */
    private fun save(what: String, quiet: Boolean = hold.burstPicture, job: () -> android.net.Uri?) {
        pending.incrementAndGet()
        work.execute {
            val t0 = SystemClock.uptimeMillis()
            val uri = try {
                job()
            } catch (e: Throwable) {   // out of memory included: the app carries on
                Log.w(TAG, "photo $what not saved: $e")
                null
            }
            val left = pending.decrementAndGet()
            Log.i(TAG, "photo $what " + (if (uri != null) "saved ($uri)" else "failed") + " in ${SystemClock.uptimeMillis() - t0} ms")
            if (uri != null) {
                saved++
                savedFiles += what
            } else failed++
            a.ui.post {
                // a held burst's pictures save quietly: it says how many when released (#496)
                if (uri == null) a.showToast("The $what couldn't be saved") else if (!quiet) a.showToast("Saved: $what")
                if (left == 0 && state == State.SAVING) state = State.IDLE
                a.refreshShutter()
            }
        }
    }

    // ------------------------------------------------------------------------------------------
    // long exposure

    private val stackTimeUp = Runnable { if (state == State.STACKING) finishStack() }

    /** The stack's size and mapping: the stream's full picture, as the screen shows it. */
    private fun stackGeometry(pl: FramePipeline): Pair<IntArray, FloatArray> {
        val lens = a.currentLens
        val sideways = (lens?.sensorOrientation ?: 90) % 180 == 90
        val nw = if (sideways) pl.inputHeight else pl.inputWidth
        val nh = if (sideways) pl.inputWidth else pl.inputHeight
        val rot = (360 - 90 * (a.display?.rotation ?: 0)) % 360
        val w = if (rot % 180 == 90) nh else nw
        val h = if (rot % 180 == 90) nw else nh
        return intArrayOf(w, h, rot) to FramePipeline.mapping(nw, nh, rot, false, w, h, DigitalZoom.factor)   // Reelmark's zoom (#498)
    }

    private fun startStack() {
        val pl = a.pipelineOrNull()
        if (pl == null || !pl.isOk || !a.sessionFeedsPipeline()) {
            state = State.IDLE
            a.showToast("Long exposures need the camera's video stream: try again in a moment")
            return
        }
        val (size, map) = stackGeometry(pl)
        if (!pl.startStack(longKind().ordinal, size[0], size[1], map)) {
            state = State.IDLE
            a.showToast("This phone's GPU can't stack frames (OpenGL ES 3 needed)")
            return
        }
        // the exposure stays as it is for the whole stack, where the lens can lock it
        aeLockBefore = Prefs.bool(Prefs.AE_LOCK)
        if ((a.currentLens?.caps?.aeLock == true || stackAeLockForTest) && !aeLockBefore) {
            Prefs.put(Prefs.AE_LOCK, true)
            a.applyRequestKeys()
        }
        name = CineAppInterface.clipName()
        stackStart = SystemClock.uptimeMillis()
        state = State.STACKING
        a.colour.showStack(true)
        val secs = Prefs.integer(Prefs.LONG_S)
        if (secs > 0) a.ui.postDelayed(stackTimeUp, secs * 1000L)
        a.showToast("Long exposure: ${longKind().short}" + if (secs > 0) ", $secs s" else ", until the shutter is pressed again")
        Log.i(TAG, "long exposure started: ${longKind().short}, " + (if (secs > 0) "$secs s" else "until the next press") +
                ", AE lock ${if (Prefs.bool(Prefs.AE_LOCK)) "on" else "off"} (was ${if (aeLockBefore) "on" else "off"})")
        a.ui.post(stackTicker)
    }

    private val stackTicker = object : Runnable {
        override fun run() {
            if (state != State.STACKING) return
            a.refreshShutter()
            a.ui.postDelayed(this, 200)
        }
    }

    private fun restoreAeLock() {
        if (Prefs.bool(Prefs.AE_LOCK) != aeLockBefore) {
            Prefs.put(Prefs.AE_LOCK, aeLockBefore)
            a.applyRequestKeys()
        }
    }

    /** Ends the stack and saves it (as JPEG for the RAW formats: a stack has no RAW). */
    /** Debug builds' test hook (stack_fail): the long exposure's read-back gives nothing (#344). */
    @Volatile var stackFailForTest = false

    /** Debug builds' test hook (stack_ae_lock_test, 1.1.9, #473): the stack locks the exposure even on
     *  a lens that doesn't list AE lock (the emulator's), so its restore can be seen. */
    @Volatile var stackAeLockForTest = false

    fun finishStack() {
        val pl = a.pipelineOrNull() ?: return cancel()
        a.ui.removeCallbacks(stackTimeUp)
        pl.stopStack()
        val frames = pl.stackFrames
        val secs = (SystemClock.uptimeMillis() - stackStart) / 1000.0
        state = State.SAVING
        restoreAeLock()
        val turn = ((a.recordRotation() - stackGeometry(pl).first[2]) % 360 + 360) % 360
        val asp = aspect()
        val f = format()
        val still = f.still ?: app.reelmark.camera.rec.Formats.Still.JPEG
        val n = "${name}_LONG"
        Log.i(TAG, "long exposure: $frames frames in ${"%.1f".format(java.util.Locale.US, secs)} s (${longKind().short}), " +
                "half-float ${pl.stackHalfFloat}")
        save("long exposure ($frames frames)") {
            // the live picture comes back whatever the read-back gives (#344: a failed one left the
            // frozen stack over the picture)
            val b = try {
                if (stackFailForTest) null else pl.grabStack()
            } finally {
                a.ui.post { a.colour.showStack(false) }
            }
            if (b == null) {
                Log.w(TAG, "long exposure: the stack couldn't be read back; the live picture is back (#344)")
                return@save null
            }
            val up = if (turn == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, Matrix().apply { postRotate(turn.toFloat()) }, true)
                    .also { if (it !== b) b.recycle() }
            PhotoSaver.saveBitmap(a, PhotoSaver.uprightCrop(up, 0, asp), n, still, quality())
        }
        a.refreshShutter()
    }

    // ------------------------------------------------------------------------------------------
    // the photo test (debug builds): one press, then a summary once everything is saved

    fun runTest(path: String, holdMs: Long) {
        val t0 = SystemClock.uptimeMillis()
        val before = saved
        val failedBefore = failed
        savedFiles.clear()
        shutter()
        // more presses, each as soon as the shutter takes one (1.3.1, #495): the time from one to the next
        val intervals = ArrayList<Long>()
        val readyTimes = ArrayList<Long>()
        var pressed = 1
        var lastAt = SystemClock.uptimeMillis()
        fun again() {
            if (pressed >= testPresses) return
            if (state == State.IDLE && Stills.queueAccepts(pending.get())) {
                val now = SystemClock.uptimeMillis()
                readyTimes += lastPressToReady
                intervals += now - lastAt
                lastAt = now
                pressed++
                shutter()
            }
            a.ui.postDelayed({ again() }, 5)
        }
        if (testPresses > 1) a.ui.postDelayed({ again() }, 5)
        // the shutter held (1.3.1, #496): the hold begins as a finger's would, and ends when released
        if (testHoldBurstMs > 0) {
            a.ui.postDelayed({ holdStart() }, PhotoRules.HOLD_AFTER_MS)
            a.ui.postDelayed({ holdStop() }, testHoldBurstMs)
        }
        val longS = Prefs.integer(Prefs.LONG_S)
        if (drive() == PhotoRules.Drive.LONG && longS == 0) a.ui.postDelayed({ shutter() }, holdMs)
        if (drive() == PhotoRules.Drive.INTERVAL) a.ui.postDelayed({ if (state == State.INTERVAL) shutter() }, holdMs)
        fun check() {
            val waited = SystemClock.uptimeMillis() - t0
            if ((state != State.IDLE || pending.get() > 0 || saved + failed == before + failedBefore || pressed < testPresses || holdActive ||
                            (testHoldBurstMs > 0 && waited < testHoldBurstMs)) && waited < 180_000) {
                a.ui.postDelayed({ check() }, 300)
                return
            }
            val o = JSONObject()
            o.put("mode", "photo")
            o.put("drive", drive().key)
            o.put("format", format().key)
            o.put("format_chosen", chosenFormat().key)
            o.put("aspect", aspect().key)
            o.put("timer_s", Prefs.integer(Prefs.PHOTO_TIMER))
            o.put("saved", saved - before)
            o.put("failed", failed - failedBefore)
            o.put("files", JSONArray(savedFiles.toList()))
            o.put("press_to_capture_ms", lastPressToCapture)
            o.put("press_to_picture_ms", lastPressToPicture)
            readyTimes += lastPressToReady
            o.put("press_to_ready_ms", JSONArray(readyTimes))   // each press: when the shutter took the next (#495)
            o.put("shot_intervals_ms", JSONArray(intervals))   // press to the next press (#495)
            o.put("presses", pressed)
            if (testHoldBurstMs > 0) {
                o.put("hold_ms", testHoldBurstMs)
                o.put("burst_taken", holdTaken)
                o.put("burst_rate", lastHoldRate)   // the rate reached (#557)
                o.put("burst_set_rate", Prefs.integer(Prefs.HOLD_RATE))
                o.put("burst_continuous", holdContinuous)
            }
            o.put("picture_size", a.preview.currentPictureSize?.let { "${it.width}x${it.height}" } ?: "")
            o.put("lens", a.currentLens?.describe() ?: "")
            o.put("waited_ms", waited)
            a.pipelineOrNull()?.let { o.put("stack_frames", it.stackFrames); o.put("stack_half_float", it.stackHalfFloat) }
            try {
                File(a.outFile(path).path).writeText(o.toString(2))
                Log.i(TAG, "photo test written: $o")
            } catch (e: Exception) {
                Log.e(TAG, "photo test not written", e)
            }
        }
        a.ui.postDelayed({ check() }, 500)
    }

    companion object {
        private const val TAG = "Reelmark"

        /** What the camera closing does to a press (1.1.9, #473): the state after, the AE lock, and
         *  for a long exposure whether the frames stacked so far are saved. */
        data class ClosePlan(val state: State, val aeLock: Boolean, val saveStack: Boolean, val message: String)

        /** The camera closed during [s] (#469, #473): a press being taken ends; a long exposure gives
         *  its AE lock back as it was before the stack ([aeLockBefore], else it stayed locked for
         *  good) and saves the [stackFrames] it has (none: says nothing was saved). Pure;
         *  unit-tested. */
        fun closePlan(s: State, stackFrames: Int, aeLockNow: Boolean, aeLockBefore: Boolean, intervalTaken: Int = 0): ClosePlan = when {
            s == State.STACKING && stackFrames > 0 -> ClosePlan(State.SAVING, aeLockBefore, true,
                    "The camera closed: the long exposure so far ($stackFrames frames) is saved")
            s == State.STACKING -> ClosePlan(State.IDLE, aeLockBefore, false,
                    "The camera closed before the long exposure had any frames: nothing saved")
            s == State.INTERVAL -> ClosePlan(State.IDLE, aeLockNow, false, "Interval pictures stopped after $intervalTaken: the camera closed")
            capturingIn(s) -> ClosePlan(State.IDLE, aeLockNow, false, "The camera closed before the picture was finished")
            else -> ClosePlan(s, aeLockNow, false, "")
        }

        /** The state after the camera closes (#469): a press being taken (a countdown, a capture, an
         *  interval run, a stack) ends; saving what is in hand goes on; idle stays idle. Pure;
         *  unit-tested. */
        fun stateAfterClose(s: State): State = if (capturingIn(s)) State.IDLE else s

        /** Whether [s] keeps the lens from changing (#364). Pure; unit-tested. */
        fun capturingIn(s: State): Boolean = s == State.COUNTDOWN || s == State.CAPTURING || s == State.INTERVAL || s == State.STACKING

        /** One saving thread: pictures are written one after another, at low priority. */
        private val work = Executors.newSingleThreadExecutor { r -> Thread(r, "rm-photo").apply { priority = Thread.NORM_PRIORITY - 1 } }
    }
}
