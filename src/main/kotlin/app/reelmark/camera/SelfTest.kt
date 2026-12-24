package app.reelmark.camera

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import app.reelmark.camera.colour.ColourPlan
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.JxlNative
import app.reelmark.camera.rec.StillWriter
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileOutputStream

/** Android counterpart of a --self-test option:
 *  adb shell am start -n app.reelmark.camera/.CineActivity --es self_test selftest.json
 *  Drives the app the way a person would (lens switching, a manual ISO, a short recording),
 *  checks the result from the app's own state and writes
 *  {"version":1,"steps":[{"step":..,"passed":..,"detail":..}]} to the app's files folder.
 */
internal class SelfTest(private val a: CineActivity, private val path: String) {
    private val steps = JSONArray()
    private var lenses: List<LensCatalog.Lens> = emptyList()
    private var lensIndex = 0
    private var startLens: LensCatalog.Lens? = null

    private fun later(ms: Long, r: () -> Unit) = a.ui.postDelayed(r, ms)

    /** Record-only check: record ~2.5 s with the lens in use, then save a still from the clip
     *  (name.png) and a summary (name.json). Started with --es record_test name [--ei lens N]. */
    fun recordOnly() {
        val hold = a.testHoldMs
        val before = ClipNotes.lastClip()
        val stillsBefore = a.stills.saved
        val failedBefore = a.stills.failed
        if (a.testProxyRace) {
            // test hook (#236): a take without a proxy is being prepared when Proxy is turned on,
            // and the press comes while the newer take is still being built
            later(1300) {
                Prefs.put(Prefs.PROXY, false)
                a.recorder.unprepare()
                a.prepareRecorder()
                Log.i(TAG, "a take without a proxy is being prepared (test, #236)")
            }
            later(1380) {
                Prefs.put(Prefs.PROXY, true)
                a.prepareRecorder()
                Log.i(TAG, "Proxy turned on while it was being prepared (test, #236)")
            }
        }
        // test hook (#334): the phone turned to another side 1 s before the press, as the
        // orientation listener sees it; a direct take is prepared again for it
        if (a.testTurnBeforePress >= 0) later(500) { a.turnForTest(a.testTurnBeforePress) }
        later(1500) {
            if (a.testProxyRace)
                Log.i(TAG, "press with preparedProxy=${a.recorder.preparedProxy} (test, #236)")
            if (a.testProxyOnAtPress) {
                // test hook (#230): Proxy turned on (as Settings does: the take is prepared again)
                // and the press made at once, while that prepare is still running
                Prefs.put(Prefs.PROXY, true)
                a.prepareRecorder()
                Log.i(TAG, "Proxy turned on just before the press (test, #230)")
            }
            a.lastPressRefusal = ""
            a.toggleRecording()
            // test hook (press_again, #368, #370): a refused press is made once more 1.5 s later
            if (a.testPressAgain) later(1500) {
                if (!a.isRecording && a.lastPressRefusal.isNotEmpty()) {
                    Log.i(TAG, "press again after '${a.lastPressRefusal}' (test)")
                    a.toggleRecording()
                }
            }
            if (a.testDoublePress)
                later(20) { a.toggleRecording() }   // start, then stop while starting (#78)
            // stills while recording (the still_format extra), spread over the take (#154, #178)
            val n = a.testStills
            for (k in 1..n)
                later(hold * k / (n + 1)) { a.stills.shoot() }
            // pause a third of the way in and go on after pause_ms (0.5.1): one clip, the pause left out;
            // with the pauses extra, that many pauses spread over the take (1.1.4, #440)
            val np = a.testPauses
            if (a.testPauseMs > 0) for (k in 1..np) later(hold * k / (np + 2)) {
                a.recorder.pause()
                later(a.testPauseMs) { a.recorder.resume() }
            }
            // half way, the LUT in use asked to be deleted (#470): it must stay until the stop
            if (a.testLutDeleteMidTake) later(hold / 2) {
                val id = Prefs.str(Prefs.LUT)
                val deleted = a.deleteLut(id)
                Log.i("SelfTest", "LUT delete during the take: $id ${if (deleted) "deleted" else "kept"}; in use now ${Prefs.str(Prefs.LUT)}, " +
                        "uploaded ${a.colour.lutUploaded()} (#470)")
            }
            // half way: the state and the running timecode (a failing proxy must not stop them, #78)
            later(hold / 2) {
                val midState = stateName(a.recState)
                val midElapsed = a.recorder.elapsedMs()
                later(hold / 2) {
                    val endElapsed = a.recorder.elapsedMs()
                    val endState = stateName(a.recState)
                    if (a.isRecording)
                        a.toggleRecording()
                    later(1500) {
                        val afterState = stateName(a.recState)
                        // a third press must be accepted again (and is stopped at once)
                        var third = false
                        if (a.testDoublePress) {
                            a.toggleRecording()
                            third = a.isRecording
                            if (third)
                                a.toggleRecording()
                        }
                        later(2500) { afterStills(SystemClock.uptimeMillis() + 25_000) {
                            val clip = ClipNotes.lastClip()
                            val size = if (clip != null && clip != before) clipSizeAs(clip, "$path.png") else null
                            try {
                                val o = JSONObject().put("clip", clip).put("size", size)
                                        .put("lens", a.currentLens?.describe() ?: "")
                                        .put("rotation", a.display?.let { it.rotation * 90 } ?: -1)
                                        .put("device_orientation", a.deviceOrientation)
                                        // how the phone counted as held, and how much of the
                                        // picture's width and height the clip shows (0.5.1)
                                        .put("held", if (a.heldUpright()) "upright" else "sideways")
                                        .put("paused_ms", a.testPauseMs)
                                        .put("rotate_to", Prefs.integer(Prefs.ROTATE_TO))
                                        .apply {
                                            val pl = a.pipelineOrNull()
                                            val wh = size?.split("x")?.mapNotNull { it.toIntOrNull() }
                                            if (pl != null && wh != null && wh.size == 2) {
                                                val (fw, fh) = ClipShape.fieldOfView(wh[0], wh[1], pl.inputWidth, pl.inputHeight, a.heldUpright())
                                                put("view_w", Math.round(fw * 100) / 100.0)
                                                put("view_h", Math.round(fh * 100) / 100.0)
                                            }
                                        }
                                        .put("press_to_start_ms", a.lastPressToStart).put("press_to_first_frame_ms", a.lastPressToFrame)
                                        .put("hold_ms", hold).put("state_mid", midState).put("elapsed_mid_ms", midElapsed)
                                        .put("state_end", endState).put("elapsed_end_ms", endElapsed)
                                        .put("state_after", afterState).put("third_press_accepted", third)
                                        .put("parts", a.partsSaved).put("frames_seen", a.lastClipFrames)
                                        .put("colour", a.colour.plan.mode.key).put("lut", a.colour.plan.lutId ?: "")
                                        .put("colour_source", a.colour.plan.source.name)
                                        .put("lut_texture", if (a.pipelineOrNull()?.lut3d == true) "3d" else "tiled")
                                        .put("lut_uploaded", a.colour.lutUploaded())
                                        .put("press_refused", a.lastPressRefusal)
                                        // the take's notes and its real proxy (#214, #215)
                                        .put("colour_note", a.takeNotes?.optString("colour_note") ?: "")
                                        .put("proxy_lut", a.takeNotes?.optString("proxy_lut") ?: "")
                                        .put("proxy_started", a.recorder.startedWithProxy)
                                        .put("stills_asked", a.testStills)
                                        .put("stills_saved", a.stills.saved - stillsBefore)
                                        .put("stills_failed", a.stills.failed - failedBefore)
                                        .put("still_format", Prefs.str(Prefs.STILL_FORMAT))
                                        .put("fps", Prefs.integer(Prefs.FPS))
                                        // 0.5.3 (#349): what the take really recorded
                                        .put("codec_recorded", a.recorder.lastStartedSpec?.let { (it.chosen ?: it.codec).key } ?: "")
                                        .put("direct", a.recorder.lastStartedSpec?.direct == true)
                                        .put("capture_fps", a.recorder.lastStartedSpec?.let { if (it.captureRate > 0) it.captureRate else it.fps.toDouble() } ?: 0.0)
                                        // 1.1.0: the rate as recorded (#299) and the colour profile (#301)
                                        .put("rate", a.recorder.lastStartedSpec?.let { TakeKind.rateLabel(it.fps, it.fractional) } ?: "")
                                        .put("colour_profile", Prefs.str(Prefs.COLOUR_PROFILE))
                                        .put("log_strength", a.colour.plan.strength.key)
                                        // track mode (1.1.0, #297): poses written, and the files' base name
                                        .put("track_rows", a.lastTrackRows)
                                        .put("track_name", a.lastTrackName)
                                        // 1.0.0 (#357): what the lens lists, so phone-test can tell "can't" from "didn't"
                                        .put("lens_high_speed", org.json.JSONArray(a.currentLens?.caps?.highSpeedFps().orEmpty()))
                                        .put("lens_hlg10", a.currentLens?.caps?.hlg10 == true)
                                        .put("lens_ten_bit", a.currentLens?.caps?.let { TakeKind.tenBitCamera(it.dynamicRange) } == true)
                                        // 0.4.0: the clip's shape, and the level as the app read it
                                        .put("clip_shape", Prefs.str(Prefs.CLIP_SHAPE))
                                        .put("level_roll", a.levelNow()?.first ?: JSONObject.NULL)
                                        .put("level_tilt", a.levelNow()?.second ?: JSONObject.NULL)
                                writeJson("$path.json", o)
                                a.afterRecordTest(path)
                            } catch (e: Exception) {
                                Log.e(TAG, "record test failed", e)
                            }
                        } }
                    }
                }
            }
        }
    }

    /** Runs [then] once the take's stills are encoded and saved (A4: a HEIC or AVIF takes about
     *  5 s on the test phone), or at [deadline]. */
    private fun afterStills(deadline: Long, then: () -> Unit) {
        if (a.stills.pendingCount() == 0 || SystemClock.uptimeMillis() > deadline) then()
        else later(250) { afterStills(deadline, then) }
    }

    fun start() {
        lenses = a.lenses.all()
        startLens = a.currentLens
        add("camera", a.preview.cameraController != null, "opened " + (a.currentLens?.describe() ?: "?") +
                " in " + (SystemClock.uptimeMillis() - a.startUptime) + " ms from start")
        lensIndex = 0
        // a manual ISO high for most lenses: after each switch the STORED value must be within
        // the new lens (#56; the old step only checked the lens's own limits)
        Prefs.edit().putBoolean(Prefs.ISO_AUTO, false).putInt(Prefs.ISO, 1600).apply()
        nextLens(StringBuilder(), true)
    }

    private fun add(step: String, ok: Boolean, detail: String) {
        steps.put(JSONObject().put("step", step).put("passed", ok).put("detail", detail))
        Log.i(TAG, "$step $ok $detail")
    }

    /** "move": switch through every lens; each must open and expose ranges clamped to it. */
    private fun nextLens(sb: StringBuilder, allOk: Boolean) {
        if (lensIndex >= lenses.size) {
            add("move", allOk && lenses.isNotEmpty(), "switched through ${lenses.size} lenses: $sb")
            val s = startLens
            if (s == null) {
                later(1500) { manualIso() }
                return
            }
            a.ui.post { a.selectLens(s) }
            // the next steps press record: only once the start lens is really open again
            whenOpen(s, SystemClock.uptimeMillis()) { manualIso() }
            return
        }
        val l = lenses[lensIndex++]
        // posted: the first switch is made from inside the camera set-up, which below Android 14
        // still counts as opening, so a direct call would only wait (#210)
        a.ui.post { a.selectLens(l) }
        // until that lens is really open: a tap while a camera opens or closes waits (#197, #211),
        // and the emulator's first front-camera open can take several seconds
        whenOpen(l, SystemClock.uptimeMillis()) {
            val lo = a.isoMin()
            val hi = a.isoMax()
            val emin = a.expMin()
            val emax = a.expMax()
            val inLens = lo >= l.isoMin && hi <= l.isoMax && emin >= l.expMin && emax <= l.expMax
            val stored = Prefs.integer(Prefs.ISO)
            val storedOk = stored in l.isoMin..l.isoMax
            val ok = a.preview.cameraController != null && a.currentLens === l && inLens && storedOk
            // the next lens starts from 1600 again, so each switch is tested from out of range
            Prefs.put(Prefs.ISO, 1600)
            val fps = Prefs.integer(Prefs.FPS)
            sb.append(l.describe()).append(" ISO ").append(lo).append('-').append(hi)
                    .append(" stored ").append(stored)
                    .append(" shutter ").append(CineActivity.shutterText(emax, fps, false))
                    .append("..").append(CineActivity.shutterText(emin, fps, false))
                    .append(if (ok) "" else " (FAILED)").append("; ")
            nextLens(sb, allOk && ok)
        }
    }

    /** Runs [then] once [l] is the app's lens with its camera open and set up (checked every
     *  300 ms; then 1 s more for the set-up's clamps), or after 10 s whatever the state. */
    private fun whenOpen(l: LensCatalog.Lens, t0: Long, then: () -> Unit) {
        later(300) {
            val open = a.currentLens === l && a.preview.cameraController != null && !a.preview.isCameraBusy
            when {
                open -> later(1000, then)
                SystemClock.uptimeMillis() - t0 > 10_000 -> then()
                else -> whenOpen(l, t0, then)
            }
        }
    }

    /** A manual ISO outside the lens's range must be clamped to it. */
    private fun manualIso() {
        val ask = 100000
        Prefs.edit().putBoolean(Prefs.SHUTTER_AUTO, false).putBoolean(Prefs.ISO_AUTO, false)
                .putInt(Prefs.ISO, a.clampIso(ask)).putLong(Prefs.EXPOSURE_NS, a.clampExposure(1_000_000_000L / 50)).apply()
        a.panel.applyExposureMode()
        later(1200) {
            val cc = a.preview.cameraController
            val got = if (cc != null && cc.captureResultHasIso()) cc.captureResultIso() else -1
            val ok = Prefs.integer(Prefs.ISO) == a.isoMax() && (got < 0 || got <= a.isoMax())
            add("clamp", ok, "asked ISO " + ask + ", set " + Prefs.integer(Prefs.ISO) + " (lens max " + a.isoMax() + "), camera reports " + got)
            Prefs.edit().putBoolean(Prefs.SHUTTER_AUTO, true).putBoolean(Prefs.ISO_AUTO, true).apply()
            a.panel.applyExposureMode()
            record()
        }
    }

    /** "act": record a short clip; check its size and shape, and save a still from it. */
    private fun record() {
        val before = ClipNotes.lastClip()
        later(1500) {   // give the recorder a moment to finish preparing
            a.toggleRecording()
            val shapeAtPress = a.clipVertical()   // (kept for the whole take)
            later(2600) {
                val rec = a.isRecording
                val started = a.recorder.elapsedMs()
                a.toggleRecording()
                later(2500) {
                    val clip = ClipNotes.lastClip()
                    val size = clipSizeAs(clip, "selftest_frame.png")
                    val wide = !shapeAtPress   // the shape the take was recorded in (ClipShape)
                    val shapeOk = size != null && (if (wide) size.matches(Regex("\\d+x\\d+")) && isWide(size) else !isWide(size))
                    val ok = rec && !a.isRecording && clip != null && clip != before && shapeOk
                    add("act", ok, "recorded " + started + " ms, clip " + size + " (" + (if (wide) "16:9 wanted" else "9:16 wanted") +
                            "), recording started " + a.lastPressToStart + " ms and first frame " + a.lastPressToFrame +
                            " ms after the press; " + clip)
                    hud()
                }
            }
        }
    }

    /** "WxH" of the finished clip, and a still from it saved as [still]. */
    private fun clipSizeAs(id: String?, still: String): String? {
        if (id == null) return null
        val r = MediaMetadataRetriever()
        try {
            if (id.startsWith("content:")) r.setDataSource(a, Uri.parse(id)) else r.setDataSource(id)
            var w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
            var h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
            val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
            if (rot == "90" || rot == "270") w = h.also { h = w }
            r.getFrameAtTime(1_000_000)?.let { f ->
                FileOutputStream(a.outFile(still)).use { f.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            return w + "x" + h
        } catch (e: Exception) {
            Log.w(TAG, "can't read clip", e)
            return null
        } finally {
            try {
                r.release()
            } catch (_: Exception) {
                // released
            }
        }
    }

    /** "hud": timecode, readouts and histogram are drawn. */
    private fun hud() {
        val sb = StringBuilder()
        var ok = a.timecode.width > 0 && a.readouts.width > 0
        for (c in a.cells) {
            ok = ok && c.value.isNotEmpty()
            sb.append(c.label).append('=').append(c.value).append(' ')
        }
        sb.append(if (a.preview.histogram != null) "histogram on" else "histogram empty")
        add("hud", ok, sb.toString().trim())
        colourAndStills()
    }

    /** "colour": the GPU's LUT does what the table says (an inverting table inverts the picture,
     *  an identity table leaves it as it was); "stills": every still format this phone offers
     *  decodes back to the picture (PSNR against the grab). On a worker thread: grabs wait for
     *  the GL thread. */
    private fun colourAndStills() {
        val pl = a.pipelineOrNull()
        if (pl == null || !pl.isOk) {
            add("colour", false, "no pipeline")
            media()
            return
        }
        Thread({
            val w = 320
            val h = 240
            val tex = FramePipeline.mapping(w, h, 0, false, w, h)
            val plain = pl.grab(w, h, tex, false, false)
            val details = StringBuilder(if (pl.lut3d) "3D LUT texture" else "tiled LUT texture")
            var ok = plain != null
            // the sizes .cube files come in, both interpolations
            for (n in intArrayOf(17, 33, 65, 17)) for (interp in Lut.Interp.entries) {
                val invert = Lut.of("invert $n", n) { r, g, b, o -> o[0] = 1 - r; o[1] = 1 - g; o[2] = 1 - b }
                val identity = Lut.of("identity $n", n) { r, g, b, o -> o[0] = r; o[1] = g; o[2] = b }
                pl.setColour(ColourPlan.Convert.NONE, invert, interp)
                val inv = pl.grab(w, h, tex, true, true)
                pl.setColour(ColourPlan.Convert.NONE, identity, interp)
                // the same frame without and with the identity LUT, in one GL task: the difference is
                // the LUT's own precision, not the live picture's change between two grabs (A5: on
                // the test phone's GPU two grabs of a dark, noisy picture differed by about 3-4)
                val pair = pl.grabPairForTest(w, h, tex)
                val before = pair?.first
                val same = pair?.second
                if (plain == null || inv == null || same == null || before == null) {
                    ok = false
                    continue
                }
                val m = mean(plain)
                val mi = mean(inv)
                val d = meanDiff(before, same)
                val good = kotlin.math.abs(m + mi - 255) < 8 && d < 4
                ok = ok && good
                details.append(String.format(java.util.Locale.US, "; %d %s: mean %.1f, inverted %.1f, identity differs by %.2f%s",
                        n, interp.name.lowercase(), m, mi, d, if (good) "" else " (FAILED)"))
            }
            a.ui.post {
                add("colour", ok, details.toString())
                a.colour.refresh()   // the person's own choice again
            }
            // stills at the full stream size, as the Still tool takes them (#154)
            val sw = pl.inputWidth
            val sh = pl.inputHeight
            val src = pl.grab(sw, sh, FramePipeline.mapping(sw, sh, 0, false, sw, sh), false, false)
            val enc = ClipRecorder.encoderList()
            val lens = a.currentLens
            val opts = Formats.stills(enc, android.os.Build.VERSION.SDK_INT, lens?.caps?.raw == true, JxlNative.loaded)
            val sb = StringBuilder("${sw}x$sh; ")
            var allOk = src != null
            if (src != null) for (o in opts) {
                val f = Formats.Still.of(o.key)
                if (!o.available || f == Formats.Still.DNG) {
                    if (!o.available) sb.append("${f.title}: not offered (${o.why}); ")
                    continue
                }
                val t0 = SystemClock.uptimeMillis()
                val bytes = StillWriter.encode(src, f)
                val t1 = SystemClock.uptimeMillis()
                val back = bytes?.let { if (f == Formats.Still.JXL) JxlNative.decode(it) else decode(it) }
                val psnr = back?.let { psnr(src, it) } ?: 0.0
                val good = psnr >= 28
                allOk = allOk && good
                sb.append(String.format(java.util.Locale.US, "%s: %d KB in %d ms, decodes at %.1f dB%s; ",
                        f.title, (bytes?.size ?: 0) / 1024, t1 - t0, psnr, if (good) "" else " (FAILED)"))
            }
            // libjxl out of memory: with a 64 KB budget it must fail cleanly (null), not abort (#192)
            if (src != null && JxlNative.loaded) {
                // real-phone run 3 read the native "rmjxl encode failed (1)" this check makes as a
                // failed JPEG XL still (0.5.2): it is expected, and said so here
                Log.i(TAG, "self-test: JPEG XL with a 64 KB budget next; its 'rmjxl encode failed' line is expected (#192)")
                val starved = JxlNative.encode(src, 95, 64L * 1024)
                val good = starved == null
                allOk = allOk && good
                sb.append("JPEG XL with a 64 KB memory budget: " + (if (good) "refused, app running" else "encoded (FAILED)") + "; ")
            }
            a.ui.post {
                add("stills", allOk, sb.toString().trim())
                media()
            }
        }, "rm-selftest").start()
    }

    private fun decode(b: ByteArray): Bitmap? = try {
        android.graphics.ImageDecoder.decodeBitmap(android.graphics.ImageDecoder.createSource(java.nio.ByteBuffer.wrap(b))) { d, _, _ ->
            d.allocator = android.graphics.ImageDecoder.ALLOCATOR_SOFTWARE
        }.copy(Bitmap.Config.ARGB_8888, false)
    } catch (e: Exception) {
        Log.w(TAG, "decode failed", e)
        null
    }

    companion object {
        private const val TAG = "SelfTest"

        fun stateName(s: RecState) = s.name.lowercase()

        private fun isWide(size: String): Boolean {
            val (w, h) = size.split("x")
            return w.toInt() > h.toInt()
        }

        private fun pixels(b: Bitmap) = IntArray(b.width * b.height).also { b.getPixels(it, 0, b.width, 0, 0, b.width, b.height) }

        private fun mean(b: Bitmap): Double = pixels(b).sumOf { ((it shr 16 and 0xFF) + (it shr 8 and 0xFF) + (it and 0xFF)) / 3.0 } / (b.width * b.height)

        private fun meanDiff(x: Bitmap, y: Bitmap): Double {
            val p = pixels(x)
            val q = pixels(y)
            var s = 0.0
            for (i in p.indices) for (sh in intArrayOf(16, 8, 0))
                s += kotlin.math.abs((p[i] shr sh and 0xFF) - (q[i] shr sh and 0xFF))
            return s / (p.size * 3)
        }

        /** PSNR of [b] against [a] (same size expected), over RGB. */
        private fun psnr(a: Bitmap, b: Bitmap): Double {
            if (a.width != b.width || a.height != b.height) return 0.0
            val p = pixels(a)
            val q = pixels(b)
            var s = 0.0
            for (i in p.indices) for (sh in intArrayOf(16, 8, 0)) {
                val d = (p[i] shr sh and 0xFF) - (q[i] shr sh and 0xFF)
                s += d * d
            }
            val mse = s / (p.size * 3)
            return if (mse <= 0) 99.0 else 10 * kotlin.math.log10(255.0 * 255.0 / mse)
        }
    }

    /** #41/#92: opening Media asks once per tile for a thumbnail, and redraws ask for none. */
    private fun media() {
        a.showTab(CineActivity.TAB_MEDIA)
        later(1800) {
            val m = a.media ?: return@later
            val tiles = m.tilesShown()
            val clips = m.clipCount()
            val first = m.thumbnailLoads
            repeat(5) { m.redrawTiles() }
            later(800) {
                val after = m.thumbnailLoads
                val ok = clips > 0 && first in 1..tiles && after == first
                add("media", ok, "$clips items (clips and photos, #302), $tiles tiles shown, $first thumbnail loads on open, $after after 5 redraws")
                // the Settings rows work out their labels once per refresh, not per redraw (#91)
                a.showTab(CineActivity.TAB_SETTINGS)
                later(1200) {
                    val s = a.settings ?: return@later
                    val once = s.labelResolves
                    s.redrawRows()
                    later(600) {
                        val twice = s.labelResolves
                        add("settings", once > 0 && twice == once, "$once labels worked out on open, " +
                                (twice - once) + " more after redrawing every row")
                        a.showTab(CineActivity.TAB_CAMERA)
                        later(800) { doublePress() }
                    }
                }
            }
        }
    }

    /** #31: two presses 20 ms apart (start, then stop while starting) leave nothing recording. */
    private fun doublePress() {
        later(1500) {
            a.toggleRecording()
            later(20) {
                a.toggleRecording()
                later(1500) {
                    val idle = !a.isRecording && !a.recorder.isRecording
                    add("double-press", idle, "two presses 20 ms apart: after 1.5 s " +
                            if (idle) "nothing is recording" else "still recording (state ${a.recState})")
                    write()
                }
            }
        }
    }

    private fun writeJson(name: String, o: JSONObject) {
        FileOutputStream(a.outFile(name)).use { it.write(o.toString(2).toByteArray()) }
    }

    private fun write() {
        try {
            writeJson(path, JSONObject().put("version", 1).put("steps", steps))
            Log.i(TAG, "wrote " + a.outFile(path))
        } catch (e: Exception) {
            Log.e(TAG, "write failed", e)
        }
        a.finish()
    }
}
