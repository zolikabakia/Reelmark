package app.reelmark.camera

import android.content.Context
import android.content.SharedPreferences

/** Every saved choice, with its default. One SharedPreferences file; reads are cached by Android,
 *  so calling these on the UI thread is cheap.
 */
object Prefs {
    // camera and lens
    const val CAMERA_ID = "camera_id"          // int, -1 = first back camera
    const val PHYSICAL_ID = "physical_id"      // String, "" = the logical camera
    const val FPS = "fps"                      // int frames per second
    const val SHUTTER_AUTO = "shutter_auto"
    const val EXPOSURE_NS = "exposure_ns"      // long, manual shutter in ns
    const val SHUTTER_LOCK = "shutter_lock"
    const val ISO_AUTO = "iso_auto"
    const val ISO = "iso"
    const val ISO_LOCK = "iso_lock"
    const val WB_AUTO = "wb_auto"
    const val WB_K = "wb_k"
    const val WB_LOCK = "wb_lock"
    const val TINT = "tint"                    // -50 .. +50
    const val EV = "ev"                        // exposure compensation steps
    const val FOCUS_AUTO = "focus_auto"
    const val FOCUS_DIST = "focus_dist"        // dioptres
    const val ZOOM = "zoom"                    // index into the zoom ratios
    const val STAB = "stab"
    const val APERTURE = "aperture"            // float, -1 = lens default

    // colour pipeline (docs/COLOUR.md)
    const val COLOUR_MODE = "colour_mode"      // none | look | log (ColourPlan.Mode)
    const val LUT = "lut"                      // b:<look id> | f:<file name>
    const val LUT_INTERP = "lut_interp"        // tetra | trilinear
    const val LUT_MEASURE = "lut_measure"      // look | log: what the monitoring tools measure
    const val LOOK_IN_PROXY = "look_in_proxy"  // with "Log recorded": the proxy carries the look (#212)

    // formats
    const val BITRATE = "bitrate"              // auto | Mbit/s
    const val CONTAINER = "container"          // mp4 (MOV is shown, greyed out, with the reason)
    const val AUDIO_FORMAT = "audio_format"    // aac (PCM likewise)
    const val STILL_FORMAT = "still_format"    // Formats.Still key

    // camera processing (only modes the lens lists; "" = the camera's default)
    const val NOISE_MODE = "noise_mode"
    const val EDGE_MODE = "edge_mode"
    const val OIS_MODE = "ois_mode"
    const val ABERRATION_MODE = "aberration_mode"
    const val TONEMAP_MODE = "tonemap_mode"
    const val STAB_PREVIEW = "stab_preview"    // preview stabilisation (Android's mode 2) instead of plain video stabilisation
    const val FACES = "faces"                  // face detection boxes
    const val TORCH = "torch"
    const val AE_LOCK = "ae_lock"
    const val AEAF_LOCKED = "aeaf_locked"          // a long press's AE/AF lock is on (cleared at start, 0.5.1)
    const val AEAF_BEFORE_FOCUS = "aeaf_before_focus" // autofocus before that lock

    // recording
    const val CODEC = "codec"                  // h264 | hevc | hevc10 | hlg | av1 (Formats.VideoCodec)
    const val QUALITY = "quality"              // engine video quality id, "" = best
    const val COLOR = "color"                  // rec709 | flat
    const val TRACK = "track_mode"               // track mode for VFX: motion and lens files (1.1.0, #297)
    const val PREVIEW_LAYOUT = "preview_layout"  // fit | bars | fill (1.1.0, #300)
    const val UI_STYLE = "ui_style"              // modern | retro (#300)
    const val FRACTIONAL = "fps_fractional"    // 23.976 / 29.97 ... instead of 24 / 30 (1.1.0, #299)
    const val LOG_STRENGTH = "log_strength"    // RM Log's strength: low | normal | strong (1.1.0, #301)
    const val COLOUR_PROFILE = "colour_profile" // the curve in one choice (#301); set from the others
    const val DROP_ACTION = "drop_action"      // warn | stop
    const val PROXY = "proxy"                  // also record a small proxy copy
    const val DIRECT_OK = "direct_ok"          // 10-bit / HLG straight from the camera where the GPU can't (#261)
    const val SLOWMO_PLAY = "slowmo_play"      // int: slow motion plays at this rate (30), 0 = its own rate (#162)
    const val LAPSE_S = "lapse_s"              // seconds between timelapse frames, "0" = off
    const val LENS_CORR = "lens_corr"          // lens-distortion correction
    const val MIC = "mic"                      // "" = automatic, else a device id
    const val MIC_ADDR = "mic_addr"            // its address (ids change on reboot)

    // photo mode (#273)
    const val CAPTURE_MODE = "capture_mode"    // photo | video (ModeSettings.Mode)
    const val PHOTO_FORMAT = "photo_format"    // PhotoRules.Format
    const val PHOTO_DRIVE = "photo_drive"      // PhotoRules.Drive
    const val PHOTO_ASPECT = "photo_aspect"    // PhotoRules.Aspect
    const val PHOTO_TIMER = "photo_timer"      // seconds, 0 = off
    const val JPEG_QUALITY = "jpeg_quality"    // 80 .. 100
    const val BURST_N = "burst_n"
    const val SHUTTER_HOLD = "shutter_hold"    // PhotoRules.HoldAction (1.3.1, #496)
    const val VIDEO_FRAME = "video_frame"      // AspectRules.VIDEO_FRAMES key (1.3.1, #494)
    const val VIDEO_FRAME_CUSTOM = "video_frame_custom"   // the custom ratio as typed
    const val PHOTO_CUSTOM_RATIO = "photo_custom_ratio"   // the custom photo shape as typed
    const val HOLD_RATE = "hold_rate"          // pictures a second, at most
    const val HOLD_MAX = "hold_max"            // pictures, at most
    const val HOLD_FORMAT = "hold_format"      // PhotoRules.HoldFormat
    const val BRACKET_N = "bracket_n"
    const val BRACKET_STEP = "bracket_step"    // EV between frames, as text ("1.0")
    const val HDR_N = "hdr_n"
    const val HDR_KEEP = "hdr_keep"            // also save the frames an HDR is fused from
    const val INTERVAL_S = "interval_s"
    const val INTERVAL_N = "interval_n"        // 0 = until stopped
    const val LONG_KIND = "long_kind"          // light | water | bulb (LongExposure.Kind)
    const val LONG_S = "long_s"                // seconds, 0 = until the shutter is pressed again

    // camera behaviour
    const val VERTICAL = "vertical"             // before 0.4.0: always vertical clips (now CLIP_SHAPE)
    const val CLIP_SHAPE = "clip_shape"          // auto | landscape | vertical (ClipShape.Mode)
    const val LEVEL_STYLE = "level_style"        // Level.Style (B12)
    const val LEVEL_COLOUR = "level_colour"      // LayoutRules.LEVEL_COLOURS key (1.4.0, #532)
    const val LEVEL_WEIGHT = "level_weight"      // thin | normal | bold (1.4.0, #532)
    const val THEME = "theme"                    // Look.PALETTES key (1.4.0, #533)
    const val REC_LOCK = "rec_lock"              // int: the recording direction lock, display rotation 0/1/3, -1 = follow the phone (1.4.0, #536)
    // the look of the screen (B13)
    const val ACCENT_COLOR = "accent_color"      // Theme.ACCENTS key
    const val OVERLAY_OPACITY = "overlay_opacity" // percent
    const val HISTO_STYLE = "histogram_style"    // colour | luma | outline
    const val READOUTS = "readouts_shown"        // all | exposure | minimal
    const val LEFT_HANDED = "left_handed"        // landscape controls on the left
    const val PICTURE_STYLE = "picture_style"    // PictureStyle key, the last one applied
    const val SHIPPED_PRESETS = "shipped_presets" // int: the shipped presets added once (0.4.0)
    const val TOUCH_ON = "touch_on"              // touch on the picture does anything at all (B11)
    const val TAP_ACTION = "tap_action"          // TouchRules.Tap
    const val HOLD_ACTION = "hold_action"        // TouchRules.Hold
    const val VOLUME_ACTION = "volume_action"  // ControlRules.Volume (0.5.0; was VOLUME_RECORD)
    const val HOLD_MS = "hold_ms"              // int: how long a long press on the picture takes
    const val BACK_TWICE = "back_twice"        // the back gesture leaves only when given twice
    const val CAM_SLOT = "cam_slot"            // "" | c1 | c2: the custom slot in use
    const val SLOT_C1 = "slot_c1"              // JSON of ControlRules.SLOT_KEYS
    const val SLOT_C2 = "slot_c2"
    const val INDICATOR = "indicator"          // none | beep | beep_flash
    const val VOLUME_RECORD = "volume_record"
    const val LOCK_WB_REC = "lock_wb_rec"
    const val SHUTTER_ANGLE = "shutter_angle"  // show shutter as an angle
    const val ANTIFLICKER = "antiflicker"      // auto | off | 50 | 60
    const val FLIP = "flip"                    // rotate 180 for adapters that invert
    const val LOCK_ORIENT = "lock_orient"
    const val LOCK_ORIENT_ROT = "lock_orient_rot"   // the display rotation (0-3) kept by the lock (B8)
    const val ROTATE_TO = "rotate_to"          // int: the rotate button's choice, display rotation 0/1/3, -1 = follow the phone (0.5.1)
    const val HIDE_WHILE_REC = "hide_while_rec" // the controls hide while recording (0.5.1)
    const val LEVEL_ON = "level_on"            // the level shows (the Monitoring tools' quick toggle, 0.5.1)
    const val HIDE_NAV = "hide_nav"            // hide the phone's navigation bar (back then takes two swipes)
    const val DOUBLE_TAP = "double_tap"        // a double tap on the picture: off | autofocus (0.5.1)
    const val MIRROR_FRONT = "mirror_front"

    // audio
    const val AUDIO_SRC = "audio_src"          // camcorder | mic | unprocessed | none
    const val CHANNELS = "channels"            // mono | stereo
    const val SAMPLE_RATE = "sample_rate"      // auto | 44100 | 48000
    const val METER = "meter"                  // vu18 | vu20 | ppm18 | ppm20

    // monitor
    const val PEAK_STYLE = "peak_style"        // edges | lines
    const val PEAK_COLOR = "peak_color"        // white | black | red | green | blue
    const val PEAK_SENS = "peak_sens"          // focus assist sensitivity 1..10 (1.1.0, #298)
    const val GUIDE_OPACITY = "guide_opacity"  // 25 | 50 | 75 | 100
    const val GUIDE_COLOR = "guide_color"
    const val SHOW_METERS = "show_meters"
    const val SHOW_HISTOGRAM = "show_histogram"
    const val SHOW_STORAGE = "show_storage"
    const val SHOW_BATTERY = "show_battery"

    // files
    const val SAVE_LOCATION = "save_location"
    const val FILENAME = "filename"            // date | reel

    // monitoring tools (toggles on the camera screen)
    const val T_FALSE = "t_false"
    const val T_SAFE = "t_safe"
    const val T_SAFE_PCT = "t_safe_pct"        // 80 | 85 | 90 | 95
    const val T_GUIDES = "t_guides"
    const val T_GUIDE_RATIO = "t_guide_ratio"  // 2.39 | 1.85 | 1.33 | 1.0 | 0.5625
    const val T_GRID = "t_grid"
    const val T_GRID_KIND = "t_grid_kind"      // thirds | cross | dot
    const val T_PEAK = "t_peak"
    const val T_ZEBRA = "t_zebra"
    const val T_ZEBRA_PCT = "t_zebra_pct"      // 75 .. 100

    // slate
    const val S_REEL = "s_reel"
    const val S_SCENE = "s_scene"
    const val S_TAKE = "s_take"
    const val S_INTERIOR = "s_interior"
    const val S_DAY = "s_day"
    const val S_GOOD = "s_good"
    const val S_PROJECT = "s_project"
    const val S_CAMERA = "s_camera"
    const val S_DIRECTOR = "s_director"
    const val S_OPERATOR = "s_operator"

    const val ONBOARDED = "onboarded"
    const val PRESETS = "presets"              // JSON object name -> settings

    lateinit var sp: SharedPreferences
        private set

    fun init(c: Context) {
        if (!::sp.isInitialized)
            sp = c.applicationContext.getSharedPreferences("reelmark", Context.MODE_PRIVATE)
        // once per version of the app: the checks found 50 ms a start on the emulator's debug
        // build (0.5.2, real-phone run 3's cold start)
        val version = net.sourceforge.opencamera.BuildConfig.VERSION_CODE
        if (sp.getInt(MIGRATED, 0) != version) {
            migrate()
            sp.edit().putInt(MIGRATED, version).apply()
        }
    }

    /** The version of the app whose settings were last brought up to date (0.5.2). */
    private const val MIGRATED = "migrated_version"

    /** Settings saved by an older version, in today's keys: 'Record vertical video' on becomes
     *  Clip shape 'Always vertical'; off becomes the new default, following the phone (0.4.0). */
    internal fun migrate() {
        // the shipped presets, once (0.4.0); deleted ones stay deleted until restored in Settings
        // ...and the photo presets once more for 0.5.0 (#273): only the sets not added before
        val added = sp.getInt(SHIPPED_PRESETS, 0)
        if (added < ShippedPresets.LATEST) {
            val all = try {
                org.json.JSONObject(sp.getString(PRESETS, "{}") ?: "{}")
            } catch (_: Exception) {
                org.json.JSONObject()
            }
            ShippedPresets.addMissing(all, added)
            sp.edit().putString(PRESETS, all.toString()).putInt(SHIPPED_PRESETS, ShippedPresets.LATEST).apply()
        }
        ModeSettings.repairTypes()
        // 'Volume keys start and stop recording' became a choice of what the keys do (0.5.0)
        if (sp.contains(VOLUME_RECORD) && !sp.contains(VOLUME_ACTION))
            sp.edit().putString(VOLUME_ACTION, ControlRules.volumeFromOld(sp.getBoolean(VOLUME_RECORD, false)).key).apply()
        if (sp.contains(VERTICAL) && !sp.contains(CLIP_SHAPE))
            sp.edit().putString(CLIP_SHAPE, if (sp.getBoolean(VERTICAL, false)) "vertical" else "auto").apply()
    }

    /** For JVM unit tests: use an in-memory preferences store. */
    internal fun useForTests(prefs: SharedPreferences) {
        sp = prefs
    }

    fun bool(k: String): Boolean = sp.getBoolean(k, boolDefault(k))

    fun boolDefault(k: String): Boolean = when (k) {
        SHUTTER_AUTO, ISO_AUTO, WB_AUTO, FOCUS_AUTO, LOCK_WB_REC, MIRROR_FRONT, LENS_CORR,
        SHOW_METERS, SHOW_HISTOGRAM, SHOW_STORAGE, SAVE_LOCATION, S_INTERIOR, S_DAY, LOOK_IN_PROXY, TOUCH_ON, DIRECT_OK, HIDE_WHILE_REC, LEVEL_ON,
        SHOW_BATTERY -> true   // the clock and battery, now the camera screen hides the phone's bars (1.4.0, #527)
        else -> false
    }

    fun str(k: String): String = sp.getString(k, strDefault(k)) ?: strDefault(k)

    fun strDefault(k: String): String = when (k) {
        CODEC -> "hevc"
        CAPTURE_MODE -> "video"
        PHOTO_FORMAT -> "jpeg"
        PHOTO_DRIVE -> "single"
        PHOTO_ASPECT -> "4:3"
        SHUTTER_HOLD -> "burst"
        VIDEO_FRAME -> "16:9"
        VIDEO_FRAME_CUSTOM -> "2.39:1"
        PHOTO_CUSTOM_RATIO -> "4:5"
        HOLD_FORMAT -> "jpeg"
        BRACKET_STEP -> "1.0"
        LONG_KIND -> "light"
        LAPSE_S -> "0"
        VOLUME_ACTION -> "system"
        DOUBLE_TAP -> "autofocus"
        CLIP_SHAPE -> "auto"
        TAP_ACTION -> "focus_exposure"
        LEVEL_STYLE -> "horizon"
        LEVEL_COLOUR -> "white"
        LEVEL_WEIGHT -> "normal"
        THEME -> "graphite"
        ACCENT_COLOR -> "amber"
        OVERLAY_OPACITY -> "70"
        HISTO_STYLE -> "colour"
        READOUTS -> "all"
        HOLD_ACTION -> "lock"
        COLOR -> "rec709"
        LOG_STRENGTH -> "normal"
        PREVIEW_LAYOUT -> "fit"
        UI_STYLE -> "modern"
        COLOUR_PROFILE -> "standard"
        COLOUR_MODE -> "none"
        LUT -> "b:rm709"
        LUT_INTERP -> "tetra"
        LUT_MEASURE -> "look"
        BITRATE -> "auto"
        CONTAINER -> "mp4"
        AUDIO_FORMAT -> "aac"
        STILL_FORMAT -> "jpeg"
        DROP_ACTION -> "warn"
        INDICATOR -> "none"
        ANTIFLICKER -> "auto"
        AUDIO_SRC -> "camcorder"
        CHANNELS -> "stereo"
        SAMPLE_RATE -> "auto"
        METER -> "vu18"
        PEAK_STYLE -> "edges"
        PEAK_COLOR -> "red"
        GUIDE_COLOR -> "white"
        FILENAME -> "date"
        T_GUIDE_RATIO -> "2.39"
        T_GRID_KIND -> "thirds"
        S_CAMERA -> "A"
        PRESETS -> "{}"
        else -> ""
    }

    fun integer(k: String): Int = sp.getInt(k, intDefault(k))

    fun intDefault(k: String): Int = when (k) {
        CAMERA_ID, ZOOM, ROTATE_TO, REC_LOCK -> -1
        FPS -> 24
        ISO -> 400
        WB_K -> 5600
        GUIDE_OPACITY -> 50
        JPEG_QUALITY -> 95
        SLOWMO_PLAY -> 30
        HOLD_MS -> 500
        BURST_N -> 10
        HOLD_RATE -> 5
        HOLD_MAX -> 50
        PEAK_SENS -> 5
        BRACKET_N -> 3
        HDR_N -> 3
        INTERVAL_S -> 5
        INTERVAL_N -> 10
        LONG_S -> 10
        T_SAFE_PCT -> 90
        T_ZEBRA_PCT -> 95
        S_REEL, S_SCENE, S_TAKE -> 1
        else -> 0
    }

    fun lng(k: String): Long = sp.getLong(k, if (k == EXPOSURE_NS) 1_000_000_000L / 48 else 0L)

    fun flt(k: String): Float = sp.getFloat(k, if (k == APERTURE) -1f else 0f)

    fun edit(): SharedPreferences.Editor = sp.edit()

    fun put(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()
    fun put(k: String, v: String) = sp.edit().putString(k, v).apply()
    fun put(k: String, v: Int) = sp.edit().putInt(k, v).apply()
    fun put(k: String, v: Long) = sp.edit().putLong(k, v).apply()
    fun put(k: String, v: Float) = sp.edit().putFloat(k, v).apply()

    /** The slate a reset keeps (#238): where the shoot is (reel, scene, take, interior/day) and
     *  who it is for (project, director, camera, operator). Mid-shoot a reset must not make the
     *  next take R1 S1 T1 with empty names, or repeat the day's first file name. */
    val SLATE_KEPT = listOf(S_REEL, S_SCENE, S_TAKE, S_INTERIOR, S_DAY, S_PROJECT, S_DIRECTOR, S_CAMERA, S_OPERATOR)

    /** Forget every setting except the onboarding flag, saved presets, the slate (#238) and what
     *  Android said about permissions (the 'blocked' flags are facts, not settings, #122). Clip
     *  notes (slate, good takes) are in their own file (ClipNotes) and are never touched (#29). */
    fun reset() {
        val onboarded = bool(ONBOARDED)
        val presets = str(PRESETS)
        val all = sp.all
        val blocked = all.filter { (k, v) -> k.startsWith("blocked_") && v is Boolean }
        // the slate, and what the app knows rather than chose (#343): which shipped presets were
        // added (so deleted ones stay deleted), the settings' version and the HEIC/AVIF figures
        val slate = all.filterKeys { it in SLATE_KEPT || resetKeeps(it) }
        val ed = sp.edit().clear().putBoolean(ONBOARDED, onboarded).putString(PRESETS, presets)
        for ((k, v) in blocked)
            ed.putBoolean(k, v as Boolean)
        for ((k, v) in slate)
            when (v) {
                is Int -> ed.putInt(k, v)
                is Boolean -> ed.putBoolean(k, v)
                is Long -> ed.putLong(k, v)
                is Float -> ed.putFloat(k, v)
                is String -> ed.putString(k, v)
            }
        ed.apply()
    }

    /** Keys Settings > Reset leaves alone besides the slate's (#343). Pure; unit-tested. */
    fun resetKeeps(key: String): Boolean = key == SHIPPED_PRESETS || key == MIGRATED || key.startsWith("still_ms_mp_") ||
            key == "still_speed_version"
}
