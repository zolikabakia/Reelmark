package app.reelmark.camera.rec

/** Which recording and still formats this phone can really produce, and why the others can't be
 *  chosen (pure: the phone's encoder list and abilities come in as plain values; unit-tested).
 *  Only what Android's own recorder (MediaRecorder), muxer (MediaMuxer) and encoders can write is
 *  offered; JPEG XL comes from Reelmark's bundled libjxl. */
object Formats {
    /** One encoder: its MIME type, the profiles it lists, the largest size it takes, and the
     *  highest frame rate it takes at a size (0 = not that size; #169). */
    class Encoder(val mime: String, val profiles: IntArray, val maxW: Int, val maxH: Int,
                  val maxFps: (Int, Int) -> Double = { _, _ -> 960.0 })

    class Option(val key: String, val title: String, val available: Boolean, val why: String = "")

    enum class VideoCodec(val key: String, val title: String, val mime: String) {
        H264("h264", "H.264 (AVC)", MIME_AVC),
        HEVC("hevc", "HEVC (H.265)", MIME_HEVC),
        HEVC10("hevc10", "HEVC 10-bit (Main 10)", MIME_HEVC),
        HDR_HLG("hlg", "HEVC HDR, HLG 10-bit", MIME_HEVC),
        AV1("av1", "AV1", MIME_AV1),
        /** VP9 in WebM (1.1.0, #299), written by Reelmark's own WebmWriter. */
        VP9("vp9", "VP9 (WebM)", MIME_VP9);

        /** The clip's container: WebM for VP9, else MP4. */
        val webm get() = this == VP9

        val tenBit get() = this == HEVC10 || this == HDR_HLG

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: HEVC
        }
    }

    const val MIME_AVC = "video/avc"
    const val MIME_HEVC = "video/hevc"
    const val MIME_AV1 = "video/av01"
    const val MIME_VP9 = "video/x-vnd.on2.vp9"
    const val MIME_HEIC = "image/vnd.android.heic"

    /** MediaCodecInfo.CodecProfileLevel.HEVCProfileMain10. */
    const val HEVC_MAIN10 = 2

    /** Android version that added MediaRecorder's AV1 encoder (API 33) and MediaMuxer's AVIF
     *  images (API 34). */
    const val SDK_AV1_RECORDER = 33
    const val SDK_AVIF_MUXER = 34
    const val SDK_HDR_PROFILE = 33

    /** The clip's own orientation only: Android already widens an encoder's width and height
     *  ranges when it declares it can swap them, so a swapped check would accept sizes an
     *  encoder refuses (#188). */
    private fun fits(e: Encoder, w: Int, h: Int) = w <= e.maxW && h <= e.maxH

    private fun has(enc: List<Encoder>, mime: String, w: Int, h: Int) = enc.any { it.mime.equals(mime, true) && fits(it, w, h) }

    private fun hasRate(enc: List<Encoder>, mime: String, w: Int, h: Int, fps: Int, profile: Int) =
            enc.any { it.mime.equals(mime, true) && fits(it, w, h) && (profile == 0 || profile in it.profiles) && it.maxFps(w, h) >= fps }

    private fun hasProfile(enc: List<Encoder>, mime: String, profile: Int) =
            enc.any { it.mime.equals(mime, true) && profile in it.profiles }

    /** The video codecs for a clip of [w] x [h] at [fps]; [hlgLens]: the lens lists the HLG10
     *  dynamic range profile and the camera has a matching HLG recording profile; [hlgSurface]:
     *  the GPU can tag its output as HLG (#164); [tenBitSurfaces]: the GPU has recordable 10-bit
     *  surfaces (#187). */
    fun videoCodecs(enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgLens: Boolean, hlgSurface: Boolean = true,
                    tenBitSurfaces: Boolean = true): List<Option> =
            VideoCodec.entries.map { c ->
                val sized = has(enc, c.mime, w, h)
                val anyEncoder = enc.any { it.mime.equals(c.mime, true) }
                val profile = if (c.tenBit) HEVC_MAIN10 else 0
                val why = when {
                    !anyEncoder -> "this phone has no ${c.title.substringBefore(' ')} encoder"
                    !sized -> "the encoder doesn't take ${w}x$h"
                    c.tenBit && !hasProfile(enc, c.mime, HEVC_MAIN10) -> "the HEVC encoder has no 10-bit (Main 10) profile"
                    !hasRate(enc, c.mime, w, h, fps, profile) -> "the encoder doesn't take ${w}x$h at $fps fps"
                    c.tenBit && !tenBitSurfaces -> "the GPU has no 10-bit surfaces to record from here"
                    c == VideoCodec.HDR_HLG && sdk < SDK_HDR_PROFILE -> "needs Android 13"
                    c == VideoCodec.HDR_HLG && !hlgLens -> "this lens offers no HLG output"
                    c == VideoCodec.HDR_HLG && !hlgSurface -> "the GPU can't tag its picture as HLG here"
                    c == VideoCodec.AV1 && sdk < SDK_AV1_RECORDER -> "Android's recorder writes AV1 from Android 13"
                    else -> ""
                }
                Option(c.key, c.title, why.isEmpty(), why)
            }

    /** What a clip really records: [wanted] if this phone can (the same rules as the Settings
     *  list), else H.264 if that can (#169); null if no encoder takes the clip's size and rate,
     *  H.264 included (#188). */
    fun choose(wanted: VideoCodec, enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgLens: Boolean, hlgSurface: Boolean,
               tenBitSurfaces: Boolean = true, pipelineTenBit: Boolean = false): VideoCodec? {
        val opts = videoCodecs(enc, sdk, w, h, fps, hlgLens, hlgSurface, tenBitSurfaces).associateBy { it.key }
        return fallbacks(wanted, pipelineTenBit).firstOrNull { opts[it.key]?.available == true }
    }

    /** The codec a clip will really be recorded as, whatever bit depth the GL pipeline has now:
     *  [wanted] if the phone takes it (GPU: [tenBitAvailable], HLG tagging [hlgSurface]), else
     *  H.264; null if nothing takes the clip. The pipeline's 8/10-bit choice and the camera's
     *  HLG10 request follow this, so a rate or size the 10-bit encoder can't take gives an 8-bit
     *  pipeline and an H.264 clip with the reason, never no recorder (#204, #205). */
    /** Whether a clip with [codec] can be prepared now (#226): a 10-bit or HLG codec needs the
     *  encoder list to decide what is really recorded (bit depth, HLG10 from the camera), so until
     *  the list is built ([encoderListReady]) nothing is prepared; an 8-bit codec never waits. */
    fun prepareNow(codec: VideoCodec, encoderListReady: Boolean): Boolean = !codec.tenBit || encoderListReady

    fun recorded(wanted: VideoCodec, enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgLens: Boolean, hlgSurface: Boolean,
                 tenBitAvailable: Boolean): VideoCodec? {
        val opts = videoCodecs(enc, sdk, w, h, fps, hlgLens, hlgSurface, tenBitAvailable).associateBy { it.key }
        // HLG that can't be recorded (no HLG lens, or the GPU refused its tag) falls back as the
        // recorder does on 10-bit surfaces: HEVC 10-bit where it takes the clip, so a refusal
        // never flips the screen's bit depth back and forth (#199, #213); then H.264
        // (an HEVC codec falls back to HEVC 8-bit before H.264: the real-phone run's 10-bit and
        // HLG takes on a GPU with no 10-bit surfaces came out H.264, A2)
        val order = listOf(wanted) + (if (wanted == VideoCodec.HDR_HLG) listOf(VideoCodec.HEVC10) else emptyList()) +
                (if (wanted.mime == MIME_HEVC) listOf(VideoCodec.HEVC) else emptyList()) + VideoCodec.H264
        return order.firstOrNull { opts[it.key]?.available == true }
    }

    /** The codecs a direct take (straight from the camera into the encoder, #261) can record
     *  (0.5.2): no GL surface sits between them, so the GPU's limits don't count; a 10-bit codec
     *  needs the camera's own 10-bit picture on this lens ([tenBitCamera]), HLG its HLG10
     *  ([hlgCamera], Android 13+). The camera's HLG recording profile isn't needed: real-phone
     *  run 3's lens listed HLG10 but HLG was refused for want of that profile, and blamed on the
     *  GPU. Pure; unit-tested. */
    fun directCodecs(enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgCamera: Boolean, tenBitCamera: Boolean): List<Option> =
            videoCodecs(enc, sdk, w, h, fps, hlgCamera, hlgSurface = true, tenBitSurfaces = true).map { o ->
                if (o.available && VideoCodec.of(o.key) == VideoCodec.VP9)
                    Option(o.key, o.title, false, "VP9 goes through the GPU pipeline, not straight from the camera")
                else if (o.available && VideoCodec.of(o.key).tenBit && !tenBitCamera)
                    Option(o.key, o.title, false, "this lens gives no 10-bit picture straight from the camera")
                else o
            }

    /** What a direct take records: [wanted] if it can, else HLG → HEVC 10-bit → HEVC → H.264
     *  (null if nothing takes the size and rate). */
    fun chooseDirect(wanted: VideoCodec, enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgCamera: Boolean,
                     tenBitCamera: Boolean): VideoCodec? {
        val opts = directCodecs(enc, sdk, w, h, fps, hlgCamera, tenBitCamera).associateBy { it.key }
        val order = listOf(wanted) + (if (wanted == VideoCodec.HDR_HLG) listOf(VideoCodec.HEVC10) else emptyList()) +
                (if (wanted.mime == MIME_HEVC) listOf(VideoCodec.HEVC) else emptyList()) + VideoCodec.H264
        return order.distinct().firstOrNull { opts[it.key]?.available == true }
    }

    /** The codec list Settings shows (0.5.2): a codec the GPU pipeline can't record but a direct
     *  take can ([direct], null when direct takes are off) is offered, saying how. Pure;
     *  unit-tested. */
    fun withDirect(pipeline: List<Option>, direct: List<Option>?): List<Option> = pipeline.map { p ->
        val d = direct?.firstOrNull { it.key == p.key }
        when {
            p.available || d == null -> p
            d.available -> Option(p.key, p.title, true, "straight from the camera (no look, proxy or stills during the take)")
            else -> Option(p.key, p.title, false, d.why)
        }
    }

    /** Why a direct take can't record [codec] ("" if it can). */
    fun whyDirect(codec: VideoCodec, enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgCamera: Boolean, tenBitCamera: Boolean): String =
            directCodecs(enc, sdk, w, h, fps, hlgCamera, tenBitCamera).firstOrNull { it.key == codec.key }?.why ?: ""

    /** What a clip may be recorded as, in order. On a 10-bit pipeline every GL surface is 10
     *  bits (RGBA1010102), which an 8-bit encoder may refuse or mis-colour, so only 10-bit codecs:
     *  HLG falls back to HEVC 10-bit, never to H.264 (#199). */
    fun fallbacks(wanted: VideoCodec, pipelineTenBit: Boolean): List<VideoCodec> =
            if (pipelineTenBit) listOf(wanted, VideoCodec.HEVC10).filter { it.tenBit }.distinct()
            // an 8-bit pipeline: HEVC 10-bit or HLG fall back to HEVC 8-bit, then H.264 (A2)
            else (listOf(wanted) + (if (wanted.mime == MIME_HEVC) listOf(VideoCodec.HEVC) else emptyList()) + VideoCodec.H264).distinct()

    /** The proxy's codec: H.264, or HEVC 10-bit on a 10-bit pipeline where the encoder takes the
     *  proxy's size; null = no proxy here (#199). */
    fun proxyCodec(enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, pipelineTenBit: Boolean): VideoCodec? {
        val c = if (pipelineTenBit) VideoCodec.HEVC10 else VideoCodec.H264
        return c.takeIf { why(it, enc, sdk, w, h, fps, false, false, true).isEmpty() }
    }

    /** Why [codec] can't record a clip of [w] x [h] at [fps] here ("" if it can), as Settings
     *  says it. */
    fun why(codec: VideoCodec, enc: List<Encoder>, sdk: Int, w: Int, h: Int, fps: Int, hlgLens: Boolean, hlgSurface: Boolean,
            tenBitSurfaces: Boolean): String =
            videoCodecs(enc, sdk, w, h, fps, hlgLens, hlgSurface, tenBitSurfaces).firstOrNull { it.key == codec.key }?.why ?: ""

    /** A codec change between 8 and 10 bits needs a pipeline with other GL surfaces (#161). */
    fun needsNewPipeline(codecKey: String, pipelineTenBit: Boolean) = VideoCodec.of(codecKey).tenBit != pipelineTenBit

    /** Seconds of recording that [freeBytes] holds at [videoBitrate] plus [audioBitrate], and
     *  the proxy's own bitrate when one is recorded too (#170). */
    fun secondsLeft(freeBytes: Long, videoBitrate: Int, audioBitrate: Int, proxy: Boolean): Long {
        // a proxy takes its size twice: recorded into pieces, then written out after the stop (#241)
        val bits = videoBitrate.toLong() + audioBitrate + if (proxy) 2L * proxyBitrate(videoBitrate) else 0
        return freeBytes * 8 / maxOf(1L, bits)
    }

    /** The proxy's video bitrate for a clip's (as ClipRecorder sets it). */
    fun proxyBitrate(videoBitrate: Int) = maxOf(1_000_000, videoBitrate / 8)

    fun containers(): List<Option> = listOf(
            Option("mp4", "MP4", true),
            Option("mov", "MOV (QuickTime)", false, "Android's recorder and muxer can only write MP4 (and WebM/3GP), not MOV"),
    )

    fun audioFormats(): List<Option> = listOf(
            Option("aac", "AAC", true),
            Option("pcm", "Uncompressed PCM", false, "MP4 written by Android can't hold uncompressed sound; MOV would, but Android can't write MOV"),
    )

    /** Key frame interval: Android's recorder chooses it itself (about one a second). */
    val keyFrameNote = "Android's recorder chooses the key-frame interval itself (about 1 s); it can't be set"

    /** Bitrate choices: "auto" follows the camera's profile; the rest are Mbit/s. */
    val BITRATES = listOf("auto", "bpp", "10", "25", "50", "100", "200")   // "bpp": from the picture size (0.5.0)

    /** The video bitrate for a choice; [auto] is the profile-based figure. */
    fun bitrate(choice: String, auto: Int): Int = choice.toIntOrNull()?.let { it * 1_000_000 } ?: auto

    enum class Still(val key: String, val title: String, val ext: String, val mime: String) {
        JPEG("jpeg", "JPEG", "jpg", "image/jpeg"),
        HEIC("heic", "HEIF / HEIC", "heic", "image/heic"),
        AVIF("avif", "AVIF", "avif", "image/avif"),
        PNG("png", "PNG", "png", "image/png"),
        WEBP("webp", "WebP", "webp", "image/webp"),
        JXL("jxl", "JPEG XL", "jxl", "image/jxl"),
        DNG("dng", "DNG (RAW)", "dng", "image/x-adobe-dng");

        companion object {
            fun of(key: String) = entries.firstOrNull { it.key == key } ?: JPEG
        }
    }

    /** A HEIC or AVIF still slower than this per megapixel greys the format out on this phone
     *  (0.5.2, real-phone run 3: 12-14 s a still, and a 9 MP HEIC that failed after 54 s); about
     *  5 s for a 12 MP picture. */
    const val SLOW_MS_PER_MP = 400

    /** Why a format measured at [msPerMp] is too slow here ("" if it isn't, or wasn't measured). */
    fun slowWhy(msPerMp: Int): String = if (msPerMp <= SLOW_MS_PER_MP) ""
    else "too slow on this phone (about %.0f s for a 12 MP picture)".format(java.util.Locale.US, msPerMp * 12 / 1000.0)

    /** The still formats; [raw]: the lens lists RAW capture; [jxl]: the JPEG XL library loaded;
     *  [msPerMp]: how long HEIC and AVIF took here, ms per megapixel (0.5.2). */
    fun stills(enc: List<Encoder>, sdk: Int, raw: Boolean, jxl: Boolean, msPerMp: Map<Still, Int> = emptyMap()): List<Option> = Still.entries.map { s ->
        val why = when (s) {
            Still.HEIC -> if (enc.none { it.mime.equals(MIME_HEVC, true) || it.mime.equals(MIME_HEIC, true) }) "this phone has no HEVC encoder"
            else slowWhy(msPerMp[s] ?: 0)
            Still.AVIF -> when {
                enc.none { it.mime.equals(MIME_AV1, true) } -> "this phone has no AV1 encoder"
                sdk < SDK_AVIF_MUXER -> "Android writes AVIF from Android 14"
                else -> slowWhy(msPerMp[s] ?: 0)
            }
            Still.JXL -> if (!jxl) "the JPEG XL library didn't load on this phone" else ""
            Still.DNG -> if (!raw) "this lens doesn't offer RAW" else ""
            else -> ""
        }
        Option(s.key, s.title, why.isEmpty(), why)
    }
}
