package app.reelmark.camera

import android.Manifest
import android.app.AlertDialog
import android.content.Context
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.util.Log
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.graphics.Bitmap
import android.os.Build
import app.reelmark.camera.colour.Lut
import app.reelmark.camera.colour.LutLibrary
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.JxlNative
import app.reelmark.camera.ui.Icons
import app.reelmark.camera.ui.PeakFilterLevels
import org.json.JSONObject

/** The Settings tab: one scrolling list in sections. A row with a value opens a page of choices;
 *  a row with a switch flips it. Every change is saved at once and applied to the camera.
 */
internal class SettingsScreen(private val a: CineActivity) {
    private val frame = FrameLayout(a).apply { setBackgroundColor(Theme.BG) }
    /** The list's scroller: where it was is kept through a rebuild of the screen (0.5.1). */
    private val scroll = ScrollView(a)

    /** How far the list is scrolled (kept when the screen is rebuilt for a new accent). */
    var scrollY: Int
        get() = scroll.scrollY
        set(v) {
            scroll.post { scroll.scrollTo(0, v) }
        }
    private val list = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(Theme.dpi(18f), Theme.dpi(8f), Theme.dpi(18f), Theme.dpi(40f))
    }
    private var page: ScrollView? = null   // open choice page
    /** Where back goes from the open page, if not to the settings list (a licence text). */
    private var pageUp: (() -> Unit)? = null
    private var landscape = false

    /** A row: a choice (key + values), a switch (key), or an action. */
    private class Item(val section: String, val title: String, val key: String? = null,
                       var labels: Array<String> = emptyArray(), var values: Array<String> = emptyArray(),
                       val toggle: Boolean = false, val action: (() -> Unit)? = null, val intValue: Boolean = false) {
        /** The shown value, worked out once per refresh rather than on every redraw: the
         *  Microphone and Resolution rows ask Android and the engine (#91). */
        var cachedLabel: String? = null
        /** Per value: whether this phone can do it, and if not, why (greyed out on the page). */
        var enabled: BooleanArray? = null
        var whys: Array<String>? = null
    }

    /** How many times a row's label was worked out (read by the self-test, #91). */
    var labelResolves = 0
        private set

    private val items = ArrayList<Item>()

    /** Which panel the list shows (0.5.1: a Video panel and a Photo panel, each mode's settings in
     *  its own, and what both share in a third). */
    enum class Panel(val title: String) { VIDEO("Video"), PHOTO("Photo"), SHARED("Camera and screen") }

    private var panel = Panel.VIDEO

    /** The panel shown (kept through a rebuild of the screen). */
    var panelShown: Panel
        get() = panel
        set(v) {
            if (v != panel) {
                panel = v
                build()
            }
        }

    init {
        frame.addView(scroll.apply { addView(list) })
        // on a tablet the list is a column of at most 640 dp, not stretched across (#414)
        frame.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            if (r - l != or - ol) {
                val s = side()
                list.setPadding(s, Theme.dpi(8f), s, Theme.dpi(40f))
                (page?.getChildAt(0))?.let { it.setPadding(s, it.paddingTop, s, it.paddingBottom) }
            }
        }
        define()
        build()
    }

    /** The side padding: as on a phone, more on a wide screen (#414). */
    private fun side(): Int = ControlRules.readingPad(frame.width, Theme.dpi(if (landscape) 48f else 18f), Theme.dpi(640f))

    fun view(): View = frame

    fun setLandscape(l: Boolean) {
        landscape = l
        val side = side()
        list.setPadding(side, Theme.dpi(8f), side, Theme.dpi(40f))
    }

    // ------------------------------------------------------------------------------------------

    private fun choice(section: String, title: String, key: String, labels: Array<String> = emptyArray(),
                       values: Array<String> = emptyArray(), intValue: Boolean = false) {
        items.add(Item(section, title, key, labels, values, intValue = intValue))
    }

    private fun toggle(section: String, title: String, key: String) {
        items.add(Item(section, title, key, toggle = true))
    }

    private fun action(section: String, title: String, r: (() -> Unit)?) {
        items.add(Item(section, title, action = r))
    }

    private fun define() {
        choice("RECORDING", "Codec", Prefs.CODEC)   // filled from the phone's encoders (Formats)
        choice("RECORDING", "Resolution", Prefs.QUALITY)   // filled from the camera
        choice("RECORDING", "Bitrate", Prefs.BITRATE, arrayOf("Auto (from the camera)", "Auto (from the picture size and codec)",
                "10 Mbit/s", "25 Mbit/s", "50 Mbit/s", "100 Mbit/s", "200 Mbit/s"),
                Formats.BITRATES.toTypedArray())
        choice("RECORDING", "Container", Prefs.CONTAINER)   // MP4; MOV greyed out with the reason
        action("RECORDING", "Key-frame interval: chosen by Android") { info("Key-frame interval", Formats.keyFrameNote) }
        choice("RECORDING", "Picture style", Prefs.PICTURE_STYLE, PictureStyle.ALL.map { it.title }.toTypedArray(),
                PictureStyle.ALL.map { it.key }.toTypedArray())
        toggle("RECORDING", "Fractional frame rates (23.976, 29.97, 59.94)", Prefs.FRACTIONAL)   // #299
        toggle("RECORDING", "Track mode for VFX (the phone's motion and the lens, as files with each clip)", Prefs.TRACK)   // #297
        // the tone curve in one choice (1.1.0, #301): the camera's own curves, or RM Log at three strengths
        choice("RECORDING", "Colour profile", Prefs.COLOUR_PROFILE,
                app.reelmark.camera.colour.ColourProfile.P.entries.map { it.title }.toTypedArray(),
                app.reelmark.camera.colour.ColourProfile.P.entries.map { it.key }.toTypedArray())
        choice("RECORDING", "When frames drop", Prefs.DROP_ACTION, arrayOf("Show a warning", "Stop recording"), arrayOf("warn", "stop"))
        toggle("RECORDING", "Also record a small proxy copy", Prefs.PROXY)
        // #261: where the GPU can't record 10-bit or HLG, straight from the camera instead
        toggle("RECORDING", "10-bit and HLG straight from the camera where the GPU can't (no look, proxy or stills during the take)", Prefs.DIRECT_OK)
        // #162: 120 and 240 fps where the lens offers them (the frame-rate ruler)
        choice("RECORDING", "Slow motion plays at", Prefs.SLOWMO_PLAY, arrayOf("30 fps (slowed down)", "24 fps (slowed down)", "Its own rate (slow it in an editor)"),
                arrayOf("30", "24", "0"), intValue = true)
        choice("RECORDING", "Timelapse", Prefs.LAPSE_S, TakeKind.LAPSE_S.map { if (it == 0.0) "Off" else "A frame every ${if (it < 1) it.toString() else it.toInt().toString()} s" }.toTypedArray(),
                TakeKind.LAPSE_S.map { if (it == 0.0) "0" else it.toString() }.toTypedArray())

        choice("CAMERA", "Clip shape", Prefs.CLIP_SHAPE, ClipShape.Mode.entries.map { it.title }.toTypedArray(),
                ClipShape.Mode.entries.map { it.key }.toTypedArray())
        // the video frame's shape (1.3.1, #494): the pipeline crops the clip to it
        choice("RECORDING", "Video frame", Prefs.VIDEO_FRAME, AspectRules.VIDEO_FRAMES.map { it.second }.toTypedArray(),
                AspectRules.VIDEO_FRAMES.map { it.first }.toTypedArray())
        choice("CAMERA", "Record start / stop cue", Prefs.INDICATOR, arrayOf("None", "Beep", "Beep and screen flash"), arrayOf("none", "beep", "beep_flash"))
        // 0.5.0: what the volume keys do (was a record toggle), the long-press time, back twice
        choice("CAMERA", "Volume keys", Prefs.VOLUME_ACTION, ControlRules.Volume.entries.map { it.title }.toTypedArray(),
                ControlRules.Volume.entries.map { it.key }.toTypedArray())
        choice("CAMERA", "Long press takes", Prefs.HOLD_MS, TouchRules.HOLD_MS.map { "$it ms" }.toTypedArray(),
                TouchRules.HOLD_MS.map { it.toString() }.toTypedArray(), intValue = true)
        toggle("CAMERA", "Back twice to leave Reelmark", Prefs.BACK_TWICE)
        // 1.4.0 (#527): the camera screen always hides the phone's bars; this is for Media and Settings
        toggle("SCREEN", "Hide the phone's navigation bar in Media and Settings (back then takes two swipes)", Prefs.HIDE_NAV)
        // 1.4.0 (#533): the themes, everywhere (the camera screen, Media, Settings and the dialogs)
        choice("SCREEN", "Theme", Prefs.THEME, Look.PALETTES.map { it.title }.toTypedArray(), Look.PALETTES.map { it.key }.toTypedArray())
        choice("SCREEN", "Accent colour", Prefs.ACCENT_COLOR, Theme.ACCENTS.values.map { it.first }.toTypedArray(),
                Theme.ACCENTS.keys.toTypedArray())
        // 1.1.0 (#300): where the picture sits, and the controls' style
        choice("SCREEN", "Preview layout", Prefs.PREVIEW_LAYOUT, ControlRules.PreviewLayout.entries.map { it.title }.toTypedArray(),
                ControlRules.PreviewLayout.entries.map { it.key }.toTypedArray())
        choice("SCREEN", "Style", Prefs.UI_STYLE, arrayOf("Modern", "Retro (compact, monospaced)"), arrayOf("modern", "retro"))
        choice("SCREEN", "Overlay opacity", Prefs.OVERLAY_OPACITY, arrayOf("40%", "55%", "70%", "85%", "100%"),
                arrayOf("40", "55", "70", "85", "100"))
        choice("SCREEN", "Histogram", Prefs.HISTO_STYLE, arrayOf("Colour", "Brightness", "Outlines"), arrayOf("colour", "luma", "outline"))
        choice("SCREEN", "Readouts shown", Prefs.READOUTS, arrayOf("All seven", "Exposure (shutter, ISO, white balance)",
                "Minimal (frame rate, shutter, ISO)"), arrayOf("all", "exposure", "minimal"))
        toggle("SCREEN", "Left-handed (controls on the left when sideways)", Prefs.LEFT_HANDED)
        choice("CAMERA", "Level", Prefs.LEVEL_STYLE, Level.Style.entries.map { it.title }.toTypedArray(),
                Level.Style.entries.map { it.key }.toTypedArray())
        // 1.4.0 (#532): the level line's colour and strength, always with a dark outline
        choice("CAMERA", "Level line colour", Prefs.LEVEL_COLOUR, LayoutRules.LEVEL_COLOURS.values.map { it.first }.toTypedArray(),
                LayoutRules.LEVEL_COLOURS.keys.toTypedArray())
        choice("CAMERA", "Level line strength", Prefs.LEVEL_WEIGHT, LayoutRules.LEVEL_WEIGHTS.map { it.second }.toTypedArray(),
                LayoutRules.LEVEL_WEIGHTS.map { it.first }.toTypedArray())
        // 1.4.0 (#536): the clip's (and photo's) direction fixed, the controls still turning with the phone
        choice("CAMERA", "Recording direction", Prefs.REC_LOCK, ClipShape.LOCKS.map { it.second }.toTypedArray(),
                ClipShape.LOCKS.map { it.first.toString() }.toTypedArray(), intValue = true)
        toggle("CAMERA", "Touch on the picture", Prefs.TOUCH_ON)
        choice("CAMERA", "A tap on the picture", Prefs.TAP_ACTION, TouchRules.Tap.entries.map { it.title }.toTypedArray(),
                TouchRules.Tap.entries.map { it.key }.toTypedArray())
        choice("CAMERA", "A long press on the picture", Prefs.HOLD_ACTION, TouchRules.Hold.entries.map { it.title }.toTypedArray(),
                TouchRules.Hold.entries.map { it.key }.toTypedArray())
        choice("CAMERA", "A double tap on the picture", Prefs.DOUBLE_TAP, TouchRules.DoubleTap.entries.map { it.title }.toTypedArray(),
                TouchRules.DoubleTap.entries.map { it.key }.toTypedArray())
        toggle("CAMERA", "Hide the controls while recording (the eye button shows them)", Prefs.HIDE_WHILE_REC)
        toggle("CAMERA", "Hold white balance while recording", Prefs.LOCK_WB_REC)
        choice("CAMERA", "Show shutter as", Prefs.SHUTTER_ANGLE, arrayOf("Speed (1/50)", "Angle (180°)"), arrayOf("false", "true"))
        choice("CAMERA", "Anti-flicker", Prefs.ANTIFLICKER, arrayOf("Auto", "Off", "50 Hz", "60 Hz"), arrayOf("auto", "off", "50", "60"))
        toggle("CAMERA", "Correct lens distortion", Prefs.LENS_CORR)
        toggle("CAMERA", "Turn picture upside down (lens adapters)", Prefs.FLIP)
        toggle("CAMERA", "Keep the current orientation", Prefs.LOCK_ORIENT)
        toggle("CAMERA", "Mirror the front camera", Prefs.MIRROR_FRONT)

        // 0.5.0: the phone's own choice and a voice input too (the person's other app's list)
        choice("AUDIO", "Input", Prefs.AUDIO_SRC, arrayOf("Automatic (the phone decides)", "Camera microphone (tuned)", "Plain microphone",
                "Unprocessed", "Voice (noise and echo reduced)", "No sound"),
                arrayOf("auto", "camcorder", "mic", "unprocessed", "voice", "none"))
        choice("AUDIO", "Microphone", Prefs.MIC)   // filled from the phone
        choice("AUDIO", "Sound format", Prefs.AUDIO_FORMAT)   // AAC; PCM greyed out with the reason
        choice("AUDIO", "Channels", Prefs.CHANNELS, arrayOf("Mono", "Stereo"), arrayOf("mono", "stereo"))
        choice("AUDIO", "Sample rate", Prefs.SAMPLE_RATE, arrayOf("Auto", "44.1 kHz", "48 kHz"), arrayOf("auto", "44100", "48000"))
        choice("AUDIO", "Meter scale", Prefs.METER, arrayOf("VU (averaged; Peak during MP4 takes), reference -18 dBFS", "VU (averaged; Peak during MP4 takes), reference -20 dBFS", "Peak (fast), reference -18 dBFS", "Peak (fast), reference -20 dBFS"),
                arrayOf("vu18", "vu20", "ppm18", "ppm20"))

        choice("MONITORING", "Focus assist style", Prefs.PEAK_STYLE, arrayOf("Sharp edges glow", "Thick coloured lines"), arrayOf("edges", "lines"))
        // 1.1.0 (#298): how fine an edge counts as in focus; noise never does
        choice("MONITORING", "Focus assist sensitivity", Prefs.PEAK_SENS,
                (PeakFilterLevels.titles).toTypedArray(), (PeakFilterLevels.values).map { it.toString() }.toTypedArray(), intValue = true)
        choice("MONITORING", "Focus assist colour", Prefs.PEAK_COLOR, arrayOf("White", "Black", "Red", "Green", "Blue"),
                arrayOf("white", "black", "red", "green", "blue"))
        choice("MONITORING", "Guide and frame opacity", Prefs.GUIDE_OPACITY, arrayOf("25%", "50%", "75%", "100%"), arrayOf("25", "50", "75", "100"), intValue = true)
        choice("MONITORING", "Guide colour", Prefs.GUIDE_COLOR, arrayOf("White", "Black", "Red", "Green", "Blue", "Amber"),
                arrayOf("white", "black", "red", "green", "blue", "amber"))
        toggle("MONITORING", "Show audio meters", Prefs.SHOW_METERS)
        toggle("MONITORING", "Show histogram", Prefs.SHOW_HISTOGRAM)
        toggle("MONITORING", "Show storage", Prefs.SHOW_STORAGE)
        toggle("MONITORING", "Show the clock and battery", Prefs.SHOW_BATTERY)

        choice("COLOUR", "LUT use", Prefs.COLOUR_MODE, arrayOf("No LUT", "Look recorded", "Log recorded, look on screen"), arrayOf("none", "look", "log"))
        // the proxy's own look: with "Log recorded" the clip keeps RM Log, the proxy the look (#212)
        toggle("COLOUR", "Look in proxy", Prefs.LOOK_IN_PROXY)
        choice("COLOUR", "LUT", Prefs.LUT)   // built-in looks and imported .cube files
        choice("COLOUR", "LUT interpolation", Prefs.LUT_INTERP, arrayOf("Tetrahedral (best)", "Trilinear"), arrayOf("tetra", "trilinear"))
        choice("COLOUR", "Monitoring tools measure", Prefs.LUT_MEASURE, arrayOf("The look (after the LUT)", "The log signal"), arrayOf("look", "log"))
        action("COLOUR", "Manage LUTs", ::openLuts)
        action("COLOUR", "About RM Log") { info("RM Log", RM_LOG_NOTE) }

        choice("STILLS", "Still format", Prefs.STILL_FORMAT)   // only what this phone can write

        // the Photo mode (#273): also on the camera screen's Drive, Format and Timer tools
        choice("PHOTO", "Photo format", Prefs.PHOTO_FORMAT, PhotoRules.Format.entries.map { it.title }.toTypedArray(),
                PhotoRules.Format.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "Photo shape", Prefs.PHOTO_ASPECT, PhotoRules.Aspect.entries.map { it.title }.toTypedArray(),
                PhotoRules.Aspect.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "JPEG quality", Prefs.JPEG_QUALITY, arrayOf("80", "90", "95", "100"), arrayOf("80", "90", "95", "100"), intValue = true)
        choice("PHOTO", "Drive", Prefs.PHOTO_DRIVE, PhotoRules.Drive.entries.map { it.title }.toTypedArray(),
                PhotoRules.Drive.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "Self-timer", Prefs.PHOTO_TIMER, PhotoRules.TIMERS.map { if (it == 0) "Off" else "$it seconds" }.toTypedArray(),
                PhotoRules.TIMERS.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Burst length", Prefs.BURST_N, PhotoRules.BURST_COUNTS.map { "$it pictures" }.toTypedArray(),
                PhotoRules.BURST_COUNTS.map { it.toString() }.toTypedArray(), intValue = true)
        // holding the shutter (1.3.1, #496)
        choice("PHOTO", "Holding the shutter", Prefs.SHUTTER_HOLD, PhotoRules.HoldAction.entries.map { it.title }.toTypedArray(),
                PhotoRules.HoldAction.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "Held burst rate", Prefs.HOLD_RATE, PhotoRules.HOLD_RATES.map { "Up to $it a second" }.toTypedArray(),
                PhotoRules.HOLD_RATES.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Held burst length", Prefs.HOLD_MAX, PhotoRules.HOLD_MAXES.map { "Up to $it pictures" }.toTypedArray(),
                PhotoRules.HOLD_MAXES.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Held burst format", Prefs.HOLD_FORMAT, PhotoRules.HoldFormat.entries.map { it.title }.toTypedArray(),
                PhotoRules.HoldFormat.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "Bracket frames", Prefs.BRACKET_N, PhotoRules.BRACKET_COUNTS.map { "$it frames" }.toTypedArray(),
                PhotoRules.BRACKET_COUNTS.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Bracket step", Prefs.BRACKET_STEP, PhotoRules.BRACKET_STEPS.map { "%.1f EV".format(java.util.Locale.US, it) }.toTypedArray(),
                PhotoRules.BRACKET_STEPS.map { "%.1f".format(java.util.Locale.US, it) }.toTypedArray())
        choice("PHOTO", "HDR frames", Prefs.HDR_N, PhotoRules.HDR_COUNTS.map { "$it exposures" }.toTypedArray(),
                PhotoRules.HDR_COUNTS.map { it.toString() }.toTypedArray(), intValue = true)
        toggle("PHOTO", "Also keep the exposures an HDR is made from", Prefs.HDR_KEEP)
        choice("PHOTO", "Interval", Prefs.INTERVAL_S, PhotoRules.INTERVALS_S.map { "Every $it seconds" }.toTypedArray(),
                PhotoRules.INTERVALS_S.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Interval pictures", Prefs.INTERVAL_N, PhotoRules.INTERVAL_COUNTS.map { if (it == 0) "Until stopped" else "$it pictures" }.toTypedArray(),
                PhotoRules.INTERVAL_COUNTS.map { it.toString() }.toTypedArray(), intValue = true)
        choice("PHOTO", "Long exposure", Prefs.LONG_KIND, PhotoRules.LongKind.entries.map { it.title }.toTypedArray(),
                PhotoRules.LongKind.entries.map { it.key }.toTypedArray())
        choice("PHOTO", "Long exposure length", Prefs.LONG_S, PhotoRules.LONG_SECONDS.map { if (it == 0) "Until the shutter is pressed again" else "$it seconds" }.toTypedArray(),
                PhotoRules.LONG_SECONDS.map { it.toString() }.toTypedArray(), intValue = true)

        choice("CAMERA PROCESSING", "Noise reduction", Prefs.NOISE_MODE)   // the lens's own modes
        choice("CAMERA PROCESSING", "Sharpening", Prefs.EDGE_MODE)
        choice("CAMERA PROCESSING", "Colour-fringe correction", Prefs.ABERRATION_MODE)
        choice("CAMERA PROCESSING", "Tone-curve quality (no LUT, standard colour)", Prefs.TONEMAP_MODE)
        choice("CAMERA PROCESSING", "Optical stabilisation", Prefs.OIS_MODE)
        toggle("CAMERA PROCESSING", "Show detected faces", Prefs.FACES)
        action("CAMERA PROCESSING", "Camera info", ::openCameraInfo)

        toggle("FILES", "Save location with clips", Prefs.SAVE_LOCATION)
        choice("FILES", "Clip names", Prefs.FILENAME, arrayOf("Date and time (RM_20261222_183000)", "Camera, reel, scene, take (A001_S01_T01)"),
                arrayOf("date", "reel"))

        action("PRESETS", "Save these settings as a preset", ::savePreset)
        action("PRESETS", "Load a preset", ::loadPreset)
        action("PRESETS", "Delete a preset", ::deletePreset)
        action("PRESETS", "Restore the shipped presets", ::restoreShipped)

        action("RESET", "Reset all settings", ::confirmReset)

        action("ABOUT", "Reelmark " + versionName(), null)
        action("ABOUT", "Built on Open Camera") {
            info("Built on Open Camera",
                    "Reelmark's camera engine comes from Open Camera by Mark Harman and contributors, " +
                            "used under the GNU General Public License version 3. Reelmark's interface is its own.")
        }
        action("ABOUT", "Licence: GNU GPL version 3") {
            info("Licence",
                    "Reelmark is free software: you may share and change it under the GNU General Public License " +
                            "version 3. It comes with no warranty. The full text is under Open-source licences.")
        }
        action("ABOUT", "Open-source licences", ::openLicences)
        action("ABOUT", "Works offline") {
            info("Works offline", "Reelmark needs no account and no internet: clips stay on this phone.")
        }
    }

    private fun dialog() = AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)

    /** Asks for a custom ratio (1.3.1, #494), shows what it read and keeps it under [key]; one Reelmark can't take
     *  (outside 1:1 to 3:1, or not a ratio) is refused with what it takes, the last one kept. */
    private fun askRatio(key: String, then: () -> Unit) {
        val field = android.widget.EditText(a).apply {
            setText(Prefs.str(key))
            setSelectAllOnFocus(true)
            inputType = android.text.InputType.TYPE_CLASS_TEXT
            setTextColor(Theme.TEXT)
        }
        dialog().setTitle("Custom ratio").setMessage(AspectRules.HOW).setView(field)
                .setPositiveButton("OK") { _, _ ->
                    val r = AspectRules.parse(field.text.toString())
                    if (r == null) a.showToast(AspectRules.HOW)
                    else {
                        Prefs.put(key, field.text.toString().trim())
                        a.showToast("Custom ratio " + AspectRules.label(r))
                    }
                    then()
                    refresh()
                }
                .setNegativeButton("Cancel") { _, _ -> then() }.showThemed()
    }

    private fun info(title: String, text: String) {
        dialog().setTitle(title).setMessage(text).setPositiveButton("OK", null).showThemed()
    }

    private fun versionName(): String = try {
        a.packageManager.getPackageInfo(a.packageName, 0).versionName ?: ""
    } catch (_: Exception) {
        ""
    }

    /** Settings opens on the panel of the mode in use. */
    fun openFor(photoMode: Boolean) {
        val want = if (photoMode) Panel.PHOTO else Panel.VIDEO
        if (want != panel) {
            panel = want
            build()
        }
    }

    private fun build() {
        list.removeAllViews()
        list.addView(TextView(a).apply {
            text = "Settings"
            setTextColor(Theme.TEXT)
            textSize = 26f
            typeface = Theme.BOLD
            setPadding(0, Theme.dpi(14f), 0, Theme.dpi(6f))
        })
        // the three panels, side by side; the one shown is lit
        val bar = LinearLayout(a).apply { orientation = LinearLayout.HORIZONTAL }
        for (p in Panel.entries) {
            bar.addView(TextView(a).apply {
                text = p.title
                textSize = 14.5f
                typeface = Theme.BOLD
                gravity = android.view.Gravity.CENTER
                setTextColor(if (p == panel) Theme.ACCENT_INK else Theme.TEXT)
                background = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = Theme.dp(10f)
                    setColor(if (p == panel) Theme.ACCENT else Theme.PANEL_HI)
                }
                isSelected = p == panel
                contentDescription = "${p.title} settings" + if (p == panel) ", shown" else ""
                setOnClickListener {
                    if (panel != p) {
                        panel = p
                        build()
                        scroll.scrollTo(0, 0)
                    }
                }
            }, LinearLayout.LayoutParams(0, Theme.dpi(44f), 1f).apply { setMargins(Theme.dpi(3f), Theme.dpi(6f), Theme.dpi(3f), Theme.dpi(2f)) })
        }
        list.addView(bar)
        var section: String? = null
        for (item in items) {
            if (panelOf(item.section) != panel) continue
            if (item.section != section) {
                section = item.section
                list.addView(TextView(a).apply {
                    text = item.section
                    setTextColor(Theme.ACCENT)
                    textSize = 12.5f
                    typeface = Theme.BOLD
                    letterSpacing = 0.08f
                    setPadding(0, Theme.dpi(22f), 0, Theme.dpi(6f))
                })
            }
            list.addView(Row(a, item), LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dpi(56f)))
        }
    }


    fun refresh() {
        for (item in items) item.cachedLabel = null
        redrawRows()
    }

    /** Redraws every row without changing anything (self-test, #91). */
    fun redrawRows() {
        for (i in 0 until list.childCount) list.getChildAt(i).invalidate()
    }

    /** Close an open choice page; false when none was open. */
    /** Whether a choice or sub page is open (the back gesture closes it first, B9). */
    fun hasPage() = page != null

    fun back(): Boolean {
        val p = page ?: return false
        pageUp?.let { up ->
            pageUp = null
            up()
            return true
        }
        frame.removeView(p)
        page = null
        topPageOnly()
        refresh()
        return true
    }

    /** TalkBack reaches only the page on top (#250's round): the rows under an open choice page,
     *  or a page under another, are hidden from it until the page closes. */
    private fun topPageOnly() {
        val n = frame.childCount
        for (i in 0 until n)
            frame.getChildAt(i).importantForAccessibility = if (i == n - 1) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun currentValue(item: Item, key: String): String = when {
        item.intValue ->Prefs.integer(key).toString()
        key == Prefs.SHUTTER_ANGLE -> Prefs.bool(Prefs.SHUTTER_ANGLE).toString()
        // the stored id may be stale after a reboot: show the microphone found by address
        key == Prefs.MIC -> Microphones.chosen(a)?.id?.toString() ?: ""
        // HLG clips have no look or log (#164): the row says what really happens
        key == Prefs.COLOUR_MODE && a.colour.blockedReason() != null -> "none"
        else -> Prefs.str(key)
    }

    private fun options(item: Item, opts: List<Formats.Option>) {
        item.values = opts.map { it.key }.toTypedArray()
        item.labels = opts.map { it.title }.toTypedArray()
        item.enabled = opts.map { it.available }.toBooleanArray()
        item.whys = opts.map { it.why }.toTypedArray()
    }

    private fun lensMode(item: Item, kind: LensCaps.Kind) {
        val ch = a.currentLens?.caps?.choices(kind).orEmpty()
        if (ch.isEmpty()) {
            item.values = arrayOf("")
            item.labels = arrayOf("Not offered by this lens")
        } else {
            item.values = ch.map { it.first }.toTypedArray()
            item.labels = ch.map { it.second }.toTypedArray()
        }
        item.enabled = null
        item.whys = null
    }

    /** The video codecs at the clip's size and rate: what the GPU pipeline records, and what a
     *  direct take (straight from the camera) records where those are on (0.5.2). */
    private fun codecList(): List<Formats.Option> {
        val lens = a.currentLens
        val size = a.clipSize()
        val fps = Prefs.integer(Prefs.FPS)
        val enc = ClipRecorder.encoderList()
        val sdk = Build.VERSION.SDK_INT
        val caps = lens?.caps
        val hlg = caps?.hlg10 == true && lens != null && ClipRecorder.hlgProfile(lens.cameraId) != null
        val pipeline = Formats.videoCodecs(enc, sdk, size[0], size[1], fps, hlg, a.pipelineOrNull()?.hlgSurfaces == true,
                a.pipelineOrNull()?.tenBitAvailable == true)
        val direct = if (!Prefs.bool(Prefs.DIRECT_OK) || sdk < Build.VERSION_CODES.TIRAMISU) null
        else Formats.directCodecs(enc, sdk, size[0], size[1], fps, caps?.hlg10 == true, caps?.let { TakeKind.tenBitCamera(it.dynamicRange) } == true)
        return Formats.withDirect(pipeline, direct)
    }

    private fun resolveChoices(item: Item) {
        when (item.key) {
            Prefs.CODEC -> {
                return options(item, codecList())   // the rate, GPU and direct route too (#169, #187, 0.5.2)
            }
            Prefs.STILL_FORMAT -> return options(item, Formats.stills(ClipRecorder.encoderList(), Build.VERSION.SDK_INT,
                    a.currentLens?.caps?.raw == true, JxlNative.loaded, StillSpeed.map()))
            // the Photo format: only what this phone and lens can write, the rest greyed with the reason (#338)
            Prefs.PHOTO_FORMAT -> {
                val raw = a.currentLens?.caps?.raw == true
                return options(item, RawRules.photoFormatOptions(raw, Formats.stills(ClipRecorder.encoderList(), Build.VERSION.SDK_INT,
                        raw, JxlNative.loaded, StillSpeed.map())))
            }
            Prefs.COLOUR_MODE -> {
                // with HLG only "No LUT" can be chosen, and the others say why (#164)
                item.enabled = null
                item.whys = null
                val why = a.colour.blockedReason() ?: return
                item.enabled = booleanArrayOf(true, false, false)
                item.whys = arrayOf("", why, why)
                return
            }
            Prefs.CONTAINER -> return options(item, Formats.containers())
            Prefs.AUDIO_FORMAT -> return options(item, Formats.audioFormats())
            Prefs.LUT -> {
                val e = LutLibrary.entries()
                item.values = e.map { it.id }.toTypedArray()
                item.labels = e.map { it.title + if (it.builtIn) "" else "  (imported)" }.toTypedArray()
                return
            }
            Prefs.NOISE_MODE -> return lensMode(item, LensCaps.Kind.NOISE)
            Prefs.EDGE_MODE -> return lensMode(item, LensCaps.Kind.EDGE)
            Prefs.ABERRATION_MODE -> return lensMode(item, LensCaps.Kind.ABERRATION)
            Prefs.TONEMAP_MODE -> return lensMode(item, LensCaps.Kind.TONEMAP)
            Prefs.OIS_MODE -> return lensMode(item, LensCaps.Kind.OIS)
        }
        val ids = arrayListOf("")
        val names = ArrayList<String>()
        when (item.key) {
            Prefs.MIC -> {
                names.add("Automatic")
                Microphones.builtIn(a).forEachIndexed { i, m ->
                    ids.add(m.id.toString())
                    names.add(Microphones.label(m, i))
                }
            }
            Prefs.QUALITY -> {
                names.add("Default (1080p where offered)")   // what the engine picks when none is chosen
                try {
                    for (q in a.preview.getSupportedVideoQuality(Prefs.integer(Prefs.FPS).toString())) {
                        ids.add(q)
                        names.add(a.preview.getCamcorderProfileDescriptionShort(q))
                    }
                } catch (_: Exception) {
                    // camera not open yet: only "best"
                }
            }
            else -> return
        }
        item.values = ids.toTypedArray()
        item.labels = names.toTypedArray()
    }

    private fun currentLabel(item: Item, key: String): String {
        item.cachedLabel?.let { return it }
        labelResolves++
        resolveChoices(item)
        val i = item.values.indexOf(currentValue(item, key))
        val label = if (i >= 0) item.labels[i] else item.labels.firstOrNull() ?: ""
        item.cachedLabel = label
        return label
    }

    /** Settings that reopen the camera wait for a take, and for a picture being taken (1.1.8,
     *  #469: a preset, Reset or a photo format change closed the camera mid-capture). */
    private fun refuseWhileRecording(): Boolean {
        if (a.isRecording) a.showToast("Stop recording to change this")
        else if (a.photo.capturing) a.showToast("Wait for the picture to be taken")
        return a.isRecording || a.photo.capturing
    }

    private fun openChoices(item: Item, key: String) {
        if (refuseWhileRecording())
            return
        resolveChoices(item)
        val side = side()   // a column on a tablet (#414)
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, Theme.dpi(8f), side, Theme.dpi(30f))
        }
        val p = ScrollView(a).apply {
            setBackgroundColor(Theme.BG)
            isClickable = true
            addView(col)
        }
        page = p
        col.addView(TextView(a).apply {
            text = "‹  " + item.title
            setTextColor(Theme.TEXT)
            textSize = 22f
            typeface = Theme.BOLD
            setPadding(0, Theme.dpi(14f), 0, Theme.dpi(16f))
            contentDescription = "Back"
            setOnClickListener { back() }
        })
        val cur = currentValue(item, key)
        item.values.forEachIndexed { k, v ->
            val ok = item.enabled?.getOrNull(k) ?: true
            val why = item.whys?.getOrNull(k).orEmpty()
            val c = Choice(a, item.labels[k], v == cur, ok, why)
            c.setOnClickListener {
                if (!ok) {
                    a.showToast(why.ifEmpty { "Not available on this phone" })
                    return@setOnClickListener
                }
                set(item, key, v)
                back()
            }
            col.addView(c, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dpi(54f)))
        }
        frame.addView(p)
        topPageOnly()
    }

    private fun set(item: Item, key: String, value: String) {
        if (key == Prefs.MIC) {
            // remember the microphone's address too: its id can change after a reboot (#54)
            val d = Microphones.find(a, value, "")
            Prefs.edit().putString(Prefs.MIC, value).putString(Prefs.MIC_ADDR, d?.address ?: "").apply()
            applyChange(key)
            return
        }
        when {
            item.intValue -> Prefs.put(key, value.toInt())
            key == Prefs.SHUTTER_ANGLE -> Prefs.put(key, value.toBoolean())
            else -> Prefs.put(key, value)
        }
        applyChange(key)
        refresh()   // the shown labels are worked out again
    }

    private fun flip(key: String) {
        if (refuseWhileRecording())
            return
        Prefs.put(key, !Prefs.bool(key))
        applyChange(key)
        refresh()
        if (key == Prefs.LOOK_IN_PROXY)
            a.colour.proxyLookNote()?.let { a.showToast(it) }   // when it has no effect now, why (#212)
    }

    /** Apply a changed setting to the running camera. */
    private fun applyChange(key: String) {
        when (key) {
            Prefs.QUALITY, Prefs.COLOR, Prefs.ANTIFLICKER ->
                a.preview.reopenCamera()   // the next clip is prepared again once the camera is set up
            Prefs.LENS_CORR -> {
                a.applyLensOutputs()
                a.preview.reopenCamera()
            }
            Prefs.CODEC -> a.codecChanged()   // 8 <-> 10 bits rebuilds the GL surfaces; HLG changes the session
            Prefs.COLOUR_PROFILE -> {
                // the profile's parts set together; the camera reopens for its curve (#301)
                val e = Prefs.edit()
                for ((k, v) in app.reelmark.camera.colour.ColourProfile.settings(
                        app.reelmark.camera.colour.ColourProfile.P.of(Prefs.str(Prefs.COLOUR_PROFILE)), Prefs.str(Prefs.COLOUR_MODE), Prefs.str(Prefs.LUT)))
                    e.putString(k, v)
                e.apply()
                a.colour.refresh()
                a.preview.reopenCamera()
            }
            Prefs.CLIP_SHAPE -> a.clipShapeChanged()   // the picture and the next clip take the new shape
            // a custom ratio is typed when chosen (1.3.1, #494)
            Prefs.VIDEO_FRAME -> if (Prefs.str(Prefs.VIDEO_FRAME) == "custom") askRatio(Prefs.VIDEO_FRAME_CUSTOM) { a.frameChanged() } else a.frameChanged()
            Prefs.PICTURE_STYLE -> PictureStyle.of(Prefs.str(Prefs.PICTURE_STYLE))?.let { style ->
                // the style's parts, set together; the camera reopens for its curve (D)
                val codecBefore = Prefs.str(Prefs.CODEC)
                val e = Prefs.edit()
                for ((k, v) in PictureStyle.settings(style)) e.putString(k, v)
                e.apply()
                a.colour.refresh()
                a.applyRequestKeys()
                if (Prefs.str(Prefs.CODEC) != codecBefore) a.codecChanged() else a.preview.reopenCamera()
            }
            Prefs.ACCENT_COLOR, Prefs.OVERLAY_OPACITY, Prefs.UI_STYLE, Prefs.THEME -> a.recreate()   // every view takes the new look
            Prefs.REC_LOCK -> a.recLockChanged()   // 1.4.0 (#536)
            Prefs.SHOW_BATTERY -> {
                a.refreshAll()
                a.relayout()
            }
            Prefs.PREVIEW_LAYOUT -> a.relayout()   // the picture box moves (#300)
            Prefs.HIDE_NAV -> a.applySystemBars()
            Prefs.HISTO_STYLE, Prefs.READOUTS, Prefs.LEFT_HANDED -> {
                a.refreshAll()
                a.relayout()
            }
            Prefs.PROXY, Prefs.SAMPLE_RATE, Prefs.BITRATE, Prefs.DIRECT_OK, Prefs.SLOWMO_PLAY, Prefs.LAPSE_S -> a.prepareRecorder()
            Prefs.COLOUR_MODE, Prefs.LUT, Prefs.LUT_INTERP, Prefs.LUT_MEASURE, Prefs.LOOK_IN_PROXY -> {
                if (key == Prefs.LUT) a.colour.retryIfFailed(Prefs.str(Prefs.LUT))   // (#200)
                a.colour.refresh()
                a.applyRequestKeys()
            }
            Prefs.NOISE_MODE, Prefs.EDGE_MODE, Prefs.ABERRATION_MODE, Prefs.TONEMAP_MODE, Prefs.OIS_MODE -> a.applyRequestKeys()
            Prefs.FACES -> a.preview.reopenCamera()
            Prefs.SAVE_LOCATION -> {
                if (Prefs.bool(Prefs.SAVE_LOCATION)) {
                    // clips are tagged from GPS only, which needs precise location (#112, #132):
                    // with none, or only 'Approximate', ask (Android offers the upgrade)
                    if (a.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
                        a.showToast("Clips get their position from GPS, which needs precise location")
                        a.requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION), 13)
                    }
                    a.app.startLocation()   // live positions only while wanted (#62)
                } else {
                    a.app.stopLocation()
                }
                a.prepareRecorder()
            }
            Prefs.AUDIO_SRC, Prefs.CHANNELS, Prefs.MIC -> {
                a.prepareRecorder()
                a.restartAudio()   // the meter listens with the new input (#50)
            }
            Prefs.METER, Prefs.SHOW_METERS -> a.restartAudio()
            Prefs.LOCK_ORIENT -> {
                // the orientation the screen has now is the one kept (B8)
                if (Prefs.bool(Prefs.LOCK_ORIENT)) Prefs.put(Prefs.LOCK_ORIENT_ROT, a.display?.rotation ?: 0)
                applyOrientationLock(a)
            }
            Prefs.FLIP, Prefs.MIRROR_FRONT -> applyPreviewTransform(a)
            Prefs.INDICATOR -> a.updateTone()   // a beep chosen now sounds at the next press (#86)
            // the Photo mode (#273): RAW and the shape change the session; the drive and its
            // counts reach the engine's burst set-up
            Prefs.PHOTO_FORMAT -> if (a.photo.on) a.modeChanged(true)
            Prefs.PHOTO_ASPECT -> if (Prefs.str(Prefs.PHOTO_ASPECT) == "custom") askRatio(Prefs.PHOTO_CUSTOM_RATIO) { if (a.photo.on) a.modeChanged(true) }
                else if (a.photo.on) a.modeChanged(true)
            Prefs.PHOTO_DRIVE, Prefs.BURST_N, Prefs.BRACKET_N, Prefs.BRACKET_STEP, Prefs.HDR_N -> if (a.photo.on) a.modeChanged(false)
            Prefs.PHOTO_TIMER, Prefs.LONG_KIND, Prefs.LONG_S, Prefs.INTERVAL_S, Prefs.INTERVAL_N, Prefs.JPEG_QUALITY -> a.refreshShutter()
        }
        a.refreshAll()
        a.startAudio()
    }

    // ---- pages: LUTs, camera info ----

    /** A page over the list with a back header; [fill] adds its rows. */
    private fun openPage(title: String, fill: (LinearLayout) -> Unit) {
        val side = side()   // a column on a tablet (#414)
        val col = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(side, Theme.dpi(8f), side, Theme.dpi(30f))
        }
        val p = ScrollView(a).apply {
            setBackgroundColor(Theme.BG)
            isClickable = true
            addView(col)
        }
        page?.let { frame.removeView(it) }
        page = p
        pageUp = null
        col.addView(TextView(a).apply {
            text = "‹  $title"
            setTextColor(Theme.TEXT)
            textSize = 22f
            typeface = Theme.BOLD
            setPadding(0, Theme.dpi(14f), 0, Theme.dpi(16f))
            contentDescription = "Back"
            setOnClickListener { back() }
        })
        fill(col)
        frame.addView(p)
        topPageOnly()
    }

    private fun text(col: LinearLayout, s: String, size: Float, color: Int, bold: Boolean = false, top: Float = 0f) =
            TextView(a).apply {
                text = s
                setTextColor(color)
                textSize = size
                typeface = if (bold) Theme.BOLD else Theme.REG
                setPadding(0, Theme.dpi(top), 0, Theme.dpi(4f))
                col.addView(this)
            }

    /** Settings > About > Open-source licences: what the APK carries, each with its licence's
     *  full text (from the APK itself, offline, #172). */
    private fun openLicences() {
        openPage("Open-source licences") { col ->
            text(col, "Reelmark carries these parts. Tap one for its licence.", 12.5f, Theme.TEXT_DIM, top = 4f)
            for (e in Licences.ALL) {
                // one tappable row: the part's name, then its licence and what it does
                val row = LinearLayout(a).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(Theme.dpi(36f), Theme.dpi(12f), 0, Theme.dpi(12f))
                    isClickable = true
                    contentDescription = "${e.name}, ${e.licence}"
                    setOnClickListener { openLicence(e) }
                }
                text(row, e.name, 16f, Theme.TEXT)
                text(row, "${e.licence}: ${e.what}", 12f, Theme.TEXT_DIM)
                col.addView(row)
                col.addView(View(a).apply { setBackgroundColor(Theme.LINE) },
                        LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, maxOf(1, Theme.dpi(1f))))
            }
        }
    }

    private fun openLicence(e: Licences.Entry) {
        openPage(e.name) { col ->
            text(col, e.licence + " — " + e.what, 13f, Theme.TEXT_DIM, top = 2f)
            // the texts' own line breaks are for 80 columns: joined into paragraphs, so they wrap
            // to the screen in portrait and landscape alike
            text(col, Licences.paragraphs(Licences.text(a, e)), 12.5f, Theme.TEXT, top = 8f).apply {
                setTextIsSelectable(true)
            }
        }
        pageUp = ::openLicences   // back goes to the list, not out of Settings
    }

    /** Settings > Manage LUTs: import, see each on a test chart, delete. */
    private fun openLuts() {
        openPage("LUTs") { col ->
            val imp = Choice(a, "Import a .cube file…", false)
            imp.setOnClickListener { a.importLut() }
            col.addView(imp, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dpi(54f)))
            text(col, "LUTs are applied to RM Log. Imported files stay on this phone, in Reelmark's own storage; " +
                    "3D tables up to ${Lut.MAX_SIZE} points (17, 33 and 65 are usual) and 1D tables.", 12.5f, Theme.TEXT_DIM, top = 8f)
            chartWork.execute { LutLibrary.dropStaleImports() }
            for (e in LutLibrary.entries()) {
                val row = LutRow(a, e)
                col.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, Theme.dpi(76f)))
                if (!e.builtIn) row.setOnClickListener {
                    dialog().setTitle("Delete ${e.title}?").setMessage("The LUT file is removed from Reelmark. Clips keep its name in their notes.")
                            .setPositiveButton("Delete") { _, _ ->
                                if (a.deleteLut(e.id)) openLuts()   // not the one in use during a take (#470)
                            }.setNegativeButton("Cancel", null).showThemed()
                }
            }
        }
    }

    /** A picked .cube file came back (CineActivity): import it off the UI thread. */
    fun onLutPicked(uri: android.net.Uri) {
        Thread({
            var imported: String? = null
            val msg = LutLibrary.import(a, uri) { imported = it }
            a.ui.post {
                // a LUT of this name that failed to load before (a preset naming a deleted file) is
                // read again now (#200)
                imported?.let { a.colour.forget(it) }
                a.showToast(msg)
                if (page != null) openLuts()
            }
        }, "rm-lut-import").start()
    }

    /** Settings > Camera info: what each lens and this phone offer. */
    private fun openCameraInfo() {
        openPage("Camera info") { col ->
            val pl = a.pipelineOrNull()
            text(col, "THIS PHONE", 12.5f, Theme.ACCENT, true, 10f)
            text(col, "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}", 14f, Theme.TEXT)
            text(col, "GPU colour pipeline: " + (if (pl?.lut3d == true) "3D LUT texture (OpenGL ES 3)" else "tiled 2D LUT texture") +
                    if (pl?.surfaces10 == true) ", 10-bit surfaces" else ", 8-bit surfaces", 14f, Theme.TEXT)
            val enc = ClipRecorder.encoderList()
            val size = a.clipSize()
            text(col, "Video codecs", 14f, Theme.TEXT_DIM, true, 8f)
            val lens = a.currentLens
            for (o in codecList())
                text(col, (if (o.available) "✓ " else "– ") + o.title + if (o.available) "" else ": " + o.why, 13.5f, if (o.available) Theme.TEXT else Theme.TEXT_DIM)
            text(col, "Stills", 14f, Theme.TEXT_DIM, true, 8f)
            for (o in Formats.stills(enc, Build.VERSION.SDK_INT, lens?.caps?.raw == true, JxlNative.loaded, StillSpeed.map()))
                text(col, (if (o.available) "✓ " else "– ") + o.title + if (o.available) "" else ": " + o.why, 13.5f, if (o.available) Theme.TEXT else Theme.TEXT_DIM)
            for (l in a.lenses.all()) {
                text(col, l.describe().uppercase() + "  (camera ${l.cameraId}" + (l.physicalId?.let { ", lens $it" } ?: "") + ")", 12.5f, Theme.ACCENT, true, 18f)
                for ((k, v) in l.caps.describe()) {
                    text(col, k, 12f, Theme.TEXT_DIM, top = 4f)
                    text(col, v, 14f, Theme.TEXT)
                }
            }
        }
    }

    // ---- presets ----

    private fun savePreset() {
        val et = EditText(a).apply {
            hint = "Preset name"
            isSingleLine = true
        }
        dialog().setTitle("Save preset").setView(et)
                .setPositiveButton("Save") { _, _ ->
                    val name = et.text.toString().trim()
                    if (name.isEmpty()) return@setPositiveButton
                    try {
                        val all = JSONObject(Prefs.str(Prefs.PRESETS))
                        all.put(name, Presets.snapshot())
                        Prefs.put(Prefs.PRESETS, all.toString())
                        a.showToast("Saved preset $name")
                    } catch (_: Exception) {
                        a.showToast("Could not save the preset")
                    }
                }
                .setNegativeButton("Cancel", null).showThemed()
    }

    private fun deletePreset() {
        try {
            val all = JSONObject(Prefs.str(Prefs.PRESETS))
            val names = all.keys().asSequence().toList()
            if (names.isEmpty()) {
                a.showToast("No presets saved")
                return
            }
            dialog().setTitle("Delete preset")
                    .setItems(names.toTypedArray()) { _, which ->
                        all.remove(names[which])
                        Prefs.put(Prefs.PRESETS, all.toString())
                        a.showToast("Preset deleted: " + names[which])
                    }
                    .setNegativeButton("Cancel", null).showThemed()
        } catch (_: Exception) {
            a.showToast("Could not read presets")
        }
    }

    /** The presets that come with Reelmark, back where deleted; the person's own stay (D). */
    private fun restoreShipped() {
        val all = try {
            JSONObject(Prefs.str(Prefs.PRESETS))
        } catch (_: Exception) {
            JSONObject()
        }
        val n = ShippedPresets.addMissing(all)
        Prefs.put(Prefs.PRESETS, all.toString())
        a.showToast(if (n == 0) "The shipped presets are all there" else "$n shipped preset${if (n == 1) "" else "s"} restored")
    }

    private fun loadPreset() {
        if (refuseWhileRecording())   // loading reopens the camera (#30)
            return
        try {
            val all = JSONObject(Prefs.str(Prefs.PRESETS))
            val names = all.keys().asSequence().toList()
            if (names.isEmpty()) {
                a.showToast("No presets saved yet")
                return
            }
            dialog().setTitle("Load preset")
                    .setItems(names.toTypedArray()) { _, which -> apply(all.optJSONObject(names[which])) }
                    .setNegativeButton("Cancel", null).showThemed()
        } catch (_: Exception) {
            a.showToast("Could not read presets")
        }
    }

    /** The camera after a preset or a reset replaced the settings. */
    private fun reapply() {
        // the lens in use stays in use, also through a rebuild and at the next start (#251)
        a.keepCurrentLens()
        // a preset or Reset that changes the codec between 8 and 10 bits needs new GL surfaces (#161)
        if (a.rebuildIfBitDepthChanged()) return
        a.settingsReplaced()   // within this lens; lens outputs, meter, cue, lens ids (#80)
        applyOrientationLock(a)
        applyPreviewTransform(a)
        // Photo or Video may have changed (a preset's mode, #273): the session follows
        a.modeChanged(true)
        a.refreshAll()
        refresh()
    }

    private fun apply(p: JSONObject?) {
        if (p == null || refuseWhileRecording()) return
        a.photo.cancel()
        // the preset's mode first, so the mode being left keeps its own settings (#273)
        Presets.modeOf(p)?.let { ModeSettings.switchTo(it) }
        Presets.apply(p)
        reapply()
        a.showToast("Preset loaded")
    }

    private fun confirmReset() {
        if (refuseWhileRecording())   // resetting reopens the camera (#30)
            return
        dialog().setTitle("Reset all settings?")
                .setMessage("Every setting goes back to how it was when Reelmark was new. Clips, their slate notes, the slate (reel, scene, take, names) and presets stay.")
                .setPositiveButton("Reset") { _, _ ->
                    // checked again at the press (1.2.2, #476): a take or a picture may have started
                    // while the dialog was open
                    if (!resetAllowedNow(a.isRecording, a.photo.capturing)) {
                        refuseWhileRecording()
                        return@setPositiveButton
                    }
                    Prefs.reset()
                    reapply()
                }
                .setNegativeButton("Cancel", null).showThemed()
    }

    // ------------------------------------------------------------------------------------------

    /** One settings row: title on the left; value + chevron, or a switch, on the right. */
    private inner class Row(c: Context, private val item: Item) : View(c) {
        private val title = Theme.text(15.5f, Theme.TEXT, Theme.REG)
        private val value = Theme.text(14.5f, Theme.TEXT_DIM, Theme.REG).apply { textAlign = Paint.Align.RIGHT }
        private val line = Theme.stroke(Theme.LINE, 1f)
        private val chev = Theme.stroke(Theme.TEXT_DIM, 1.6f)
        private val track = Theme.fill(Theme.PANEL_HI)
        private val knob = Theme.fill(Theme.TEXT)
        private val r = RectF()

        init {
            contentDescription = item.title
            // a row that does something is clickable, so TalkBack's click opens or flips it (#253)
            isClickable = item.action != null || item.key != null
        }

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            val cy = h / 2
            c.drawLine(0f, h - 1, w, h - 1, line)
            val key = item.key
            val active = item.action != null || key != null
            // what TalkBack reads: the title with the value, or with on / off (#253)
            val desc = rowDescription(item.title, if (key != null && !item.toggle) currentLabel(item, key) else null,
                    item.toggle && key != null, item.toggle && key != null && Prefs.bool(key))   // only a switch is a boolean
            if (contentDescription != desc) contentDescription = desc
            title.color = if (active) Theme.TEXT else Theme.TEXT_DIM
            var right = w
            if (item.toggle && key != null) {
                val on = Prefs.bool(key)
                val tw = Theme.dp(46f)
                val th = Theme.dp(26f)
                r.set(w - tw, cy - th / 2, w, cy + th / 2)
                track.color = if (on) Theme.ACCENT else Theme.PANEL_HI
                c.drawRoundRect(r, th / 2, th / 2, track)
                knob.color = if (on) Theme.ACCENT_INK else Theme.TEXT_DIM
                c.drawCircle(if (on) r.right - th / 2 else r.left + th / 2, cy, th / 2 - Theme.dp(3f), knob)
                right = w - tw - Theme.dp(12f)
            } else if (key != null) {
                Icons.draw(c, Icons.RIGHT, w - Theme.dp(8f), cy, Theme.dp(16f), chev)
                var v = currentLabel(item, key)
                val max = w * 0.42f
                while (value.measureText(v) > max && v.length > 4) v = v.dropLast(1)
                c.drawText(v, w - Theme.dp(22f), cy + Theme.dp(5f), value)
                right = w - Theme.dp(22f) - value.measureText(v) - Theme.dp(12f)
            } else if (item.action != null) {
                Icons.draw(c, Icons.RIGHT, w - Theme.dp(8f), cy, Theme.dp(16f), chev)
                right = w - Theme.dp(26f)
            }
            var t = item.title
            while (title.measureText(t) > right && t.length > 4) t = t.dropLast(1)
            if (t != item.title) t = t.dropLast(1) + "…"
            c.drawText(t, 0f, cy + Theme.dp(5.5f), title)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP)
                performClick()
            return true
        }

        /** A tap, or TalkBack's click (#253). */
        override fun performClick(): Boolean {
            super.performClick()
            val key = item.key
            when {
                item.toggle && key != null -> flip(key)
                key != null -> openChoices(item, key)
                else -> item.action?.invoke()
            }
            invalidate()
            return true
        }
    }

    /** A choice on a choice page, ticked when current; greyed out with its reason when this
     *  phone can't do it. */
    private class Choice(c: Context, private val label: String, private val on: Boolean,
                         private val ok: Boolean = true, private val why: String = "") : View(c) {
        private val txt = Theme.text(16f, if (!ok) Theme.TEXT_OFF else if (on) Theme.ACCENT else Theme.TEXT, Theme.REG)
        private val small = Theme.text(12f, Theme.TEXT_DIM, Theme.REG)
        private val tick = Theme.stroke(Theme.ACCENT, 2.4f)
        private val line = Theme.stroke(Theme.LINE, 1f)

        init {
            contentDescription = if (ok) label else "$label, not available: $why"
            isSelected = on   // TalkBack says which option is current (#253)
        }

        override fun onDraw(c: Canvas) {
            val h = height.toFloat()
            c.drawLine(0f, h - 1, width.toFloat(), h - 1, line)
            if (!ok && why.isNotEmpty()) {
                c.drawText(label, Theme.dp(36f), h / 2 - Theme.dp(2f), txt)
                var w = why
                while (small.measureText(w) > width - Theme.dp(44f) && w.length > 4) w = w.dropLast(1)
                if (w != why) w = w.dropLast(1) + "…"
                c.drawText(w, Theme.dp(36f), h / 2 + Theme.dp(15f), small)
                return
            }
            c.drawText(label, Theme.dp(36f), h / 2 + Theme.dp(6f), txt)
            if (on)
                Icons.draw(c, Icons.CHECK, Theme.dp(14f), h / 2, Theme.dp(20f), tick)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP)
                performClick()
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }

    /** One LUT on the LUTs page: its look on a test chart (made off the UI thread), name and
     *  kind; an imported one is deleted with a tap. */
    private inner class LutRow(c: Context, private val e: LutLibrary.Entry) : View(c) {
        private var swatch: Bitmap? = null
        private var failed = false
        private val title = Theme.text(15.5f, Theme.TEXT, Theme.REG)
        private val sub = Theme.text(12.5f, Theme.TEXT_DIM, Theme.REG)
        private val line = Theme.stroke(Theme.LINE, 1f)
        private val r = RectF()

        init {
            contentDescription = e.title + if (e.builtIn) ", built in" else ", imported; tap to delete"
            chartWork.execute {
                if (gone) return@execute   // the page was closed or rebuilt meanwhile
                val l = LutLibrary.load(e.id)
                val bmp = try {
                    l?.let { chart(it) }
                } catch (_: Throwable) {   // OutOfMemoryError: no chart, no crash (#167)
                    null
                }
                a.ui.post {
                    swatch = bmp
                    failed = l == null
                    invalidate()
                }
            }
        }

        @Volatile private var gone = false

        override fun onDetachedFromWindow() {
            super.onDetachedFromWindow()
            gone = true
        }

        override fun onDraw(c: Canvas) {
            val h = height.toFloat()
            c.drawLine(0f, h - 1, width.toFloat(), h - 1, line)
            val sw = Theme.dp(150f)
            r.set(0f, Theme.dp(8f), sw, h - Theme.dp(8f))
            swatch?.let { c.drawBitmap(it, null, r, null) }
            val x = sw + Theme.dp(14f)
            c.drawText(e.title, x, h / 2 - Theme.dp(2f), title)
            val kind = when {
                failed -> "can't be read"
                e.builtIn -> "built in, generated by Reelmark"
                else -> "imported, ${(e.bytes + 1023) / 1024} KB, tap to delete"
            }
            c.drawText(kind, x, h / 2 + Theme.dp(16f), sub)
        }

        override fun onTouchEvent(ev: MotionEvent): Boolean {
            if (ev.actionMasked == MotionEvent.ACTION_UP)
                performClick()
            return true
        }

        override fun performClick(): Boolean = super.performClick()
    }

    companion object {
        /** What TalkBack reads for a settings row (#253): "title, value" for a row with a value,
         *  "title, on" or "title, off" for a switch, the title alone for a page link. Pure. */
        fun rowDescription(title: String, value: String?, toggle: Boolean, on: Boolean): String = when {
            toggle -> title + if (on) ", on" else ", off"
            !value.isNullOrEmpty() -> "$title, $value"
            else -> title
        }

        /** Manage LUTs' charts are made one at a time on this one thread, never one thread per
         *  LUT at every open (#167). */
        private val chartWork = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
            Thread(r, "rm-lut-chart").apply { priority = Thread.MIN_PRIORITY }
        }

        /** What Settings > About RM Log says (docs/COLOUR.md has the full description). */
        const val RM_LOG_NOTE = "RM Log is Reelmark's own log curve. Above a linear toe, every stop of light gets the same " +
                "share of the code values (0.08 a stop): code = 0.95 + 0.08 × log2(light), where light 1.0 is the " +
                "brightest the sensor holds and 0.18 is mid grey (code 0.75). Below 0.0012 the curve is a straight line " +
                "down to code 0.06. Colours stay in the camera's Rec.709 primaries. Where the camera takes a tone curve " +
                "it records RM Log itself; otherwise the GPU makes it from the standard picture. The built-in LUTs turn " +
                "RM Log back into Rec.709 looks; imported .cube files are applied to RM Log too."

        /** A test chart in RM Log (a grey ramp over 9 stops above, colour patches below) through [lut]. */
        fun chart(lut: Lut): Bitmap {
            val w = 240
            val h = 80
            val px = IntArray(w * h)
            fun code(v: Double) = (app.reelmark.camera.colour.RmLog.encode(v).coerceIn(0.0, 1.0) * 255 + 0.5).toInt()
            for (y in 0 until h) for (x in 0 until w) {
                px[y * w + x] = if (y < h / 2) {
                    val g = code(Math.pow(2.0, -9.0 + 9.0 * x / (w - 1)))
                    (0xFF shl 24) or (g shl 16) or (g shl 8) or g
                } else {
                    // twelve hues at mid-grey brightness, saturated
                    val hue = (x * 12 / w) / 12.0 * 6
                    val f = hue - Math.floor(hue)
                    val (r, gr, b) = when (hue.toInt()) {
                        0 -> Triple(1.0, f, 0.0)
                        1 -> Triple(1 - f, 1.0, 0.0)
                        2 -> Triple(0.0, 1.0, f)
                        3 -> Triple(0.0, 1 - f, 1.0)
                        4 -> Triple(f, 0.0, 1.0)
                        else -> Triple(1.0, 0.0, 1 - f)
                    }
                    (0xFF shl 24) or (code(0.05 + 0.4 * r) shl 16) or (code(0.05 + 0.4 * gr) shl 8) or code(0.05 + 0.4 * b)
                }
            }
            lut.apply(px, Lut.Interp.TETRAHEDRAL)
            return Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888)
        }

        /** The lock keeps the orientation the screen had when it was turned on, also after a
         *  restart (B8: 'locked' alone took whatever orientation the app happened to start in). */
        /** The panel a section belongs to (0.5.1). Pure; unit-tested. */
        fun panelOf(section: String): Panel = when (section) {
            "RECORDING", "AUDIO", "COLOUR", "STILLS" -> Panel.VIDEO
            "PHOTO" -> Panel.PHOTO
            else -> Panel.SHARED
        }

        fun applyOrientationLock(a: CineActivity) {
            // the camera screen's rotate button first (0.5.1): it turns Reelmark without the
            // system's auto-rotate, and the clips follow it
            val rotateTo = Prefs.integer(Prefs.ROTATE_TO)
            val cr = a.contentResolver
            val auto = try {
                android.provider.Settings.System.getInt(cr, android.provider.Settings.System.ACCELEROMETER_ROTATION, 1) == 1
            } catch (_: Exception) {
                true
            }
            val userRot = try {
                android.provider.Settings.System.getInt(cr, android.provider.Settings.System.USER_ROTATION, 0)
            } catch (_: Exception) {
                0
            }
            val place = a.orientationPlace()
            val want = orientationRequest(rotateTo, Prefs.bool(Prefs.LOCK_ORIENT), Prefs.integer(Prefs.LOCK_ORIENT_ROT), auto, userRot, place)
            if (a.requestedOrientation != want) a.requestedOrientation = want
            Log.i("Reelmark", "orientation " + when {
                place == Place.VIEWER -> "follows the phone in the viewer (#503)"
                rotateTo in 0..3 -> "turned by the rotate button: rotation ${rotateTo * 90}"
                Prefs.bool(Prefs.LOCK_ORIENT) -> "lock on: rotation ${Prefs.integer(Prefs.LOCK_ORIENT_ROT) * 90}"
                !auto && place == Place.CAMERA -> "kept by the system's auto-rotate off: rotation ${userRot * 90}, asked for as fixed (#489)"
                !auto -> "the system's own (auto-rotate off, its rotate button offered) off the camera screen (#503)"
                else -> "lock off"
            })
        }

        /** Whether Reset may go ahead at the confirm's press (1.2.2, #476): not during a take nor while a
         *  picture is being taken (a countdown, a capture, an interval or a long exposure). Pure;
         *  unit-tested. */
        fun resetAllowedNow(recording: Boolean, capturing: Boolean): Boolean = !recording && !capturing

        /** The screen orientation asked for (1.2.2, #489): the rotate button's ([rotateTo] 0-3), the
         *  lock's ([lockRot]), or following the phone; with the system's auto-rotate off the rotation the
         *  system keeps ([userRotation]) is asked for as a fixed one, which it already is: while an app
         *  lets the screen turn, Android offers its own round rotate button in the corner whenever the
         *  phone is turned, and it lay over the Photo tab. Reelmark's rotate button turns the screen
         *  instead. Pure; unit-tested. */
        fun orientationRequest(rotateTo: Int, lockOn: Boolean, lockRot: Int, autoRotate: Boolean, userRotation: Int,
                               place: Place = Place.CAMERA): Int = when {
            // a clip or photo open in the viewer follows the phone, whatever keeps the camera screen (1.3.0, #503)
            place == Place.VIEWER -> ActivityInfo.SCREEN_ORIENTATION_FULL_SENSOR
            rotateTo in 0..3 -> lockedOrientation(rotateTo)
            lockOn -> lockedOrientation(lockRot)
            // the fixed request (#489) is the camera screen's; Media and Settings keep the system's own rule,
            // its rotate button included, so they can turn sideways again (1.3.0, #503)
            !autoRotate && place == Place.CAMERA -> lockedOrientation(userRotation and 3)
            else -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
        }

        /** Where the person is, for the orientation asked for (1.3.0, #503). */
        enum class Place { CAMERA, OTHER_TAB, VIEWER }

        /** The screen orientation that keeps display rotation [rotation] (0-3). Pure. */
        fun lockedOrientation(rotation: Int): Int = when (rotation) {
            1 -> ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            2 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            3 -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }

        /** Upside-down picture for inverting lens adapters; front camera shown unmirrored if asked. */
        fun applyPreviewTransform(a: CineActivity) {
            val v = a.previewHost
            v.rotation = if (Prefs.bool(Prefs.FLIP)) 180f else 0f
            val front = a.currentLens?.front == true
            // the engine mirrors the front camera like a mirror; flip it back when asked not to
            v.scaleX = if (front && !Prefs.bool(Prefs.MIRROR_FRONT)) -1f else 1f
        }
    }
}
