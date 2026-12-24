package app.reelmark.camera.rec

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer

/** A VP9 clip in WebM (1.1.0, #299): Android's MediaRecorder has no VP9 encoder, so Reelmark writes
 *  these itself. The GPU pipeline draws into the VP9 encoder's input surface as it does into
 *  MediaRecorder's; the sound is recorded with AudioRecord and encoded as Opus (WebM's sound;
 *  none when the phone has no Opus encoder); MediaMuxer writes the WebM file. Pause leaves its
 *  time out of the clip. One take, no roll-over (WebM has no 4 GB limit) and no proxy. */
class WebmWriter(private val fd: FileDescriptor, private val w: Int, private val h: Int, private val fps: Int,
                 private val bitrate: Int, private val audio: Boolean, private val audioSource: Int, private val channels: Int,
                 private val audioBitrate: Int, private val mic: AudioDeviceInfo?) {
    private var video: MediaCodec? = null
    private var sound: MediaCodec? = null
    private var record: AudioRecord? = null
    private var muxer: MediaMuxer? = null
    /** The encoder's input surface, for the pipeline. */
    var surface: Surface? = null
        private set
    private val lock = Object()
    private var videoTrack = -1
    private var soundTrack = -1
    private var started = false
    private val waiting = ArrayList<Triple<Boolean, ByteArray, MediaCodec.BufferInfo>>()
    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var pausedAtUs = 0L
    @Volatile private var pauseOffsetUs = 0L
    @Volatile private var baseUs = -1L
    @Volatile private var amplitude = 0
    private var videoThread: Thread? = null
    private var soundThread: Thread? = null
    /** Whether the clip has its sound (an Opus encoder was found). */
    var withSound = false
        private set

    @SuppressLint("MissingPermission")   // RECORD_AUDIO is asked for before any take
    fun prepare() {
        val vf = MediaFormat.createVideoFormat(Formats.MIME_VP9, w, h).apply {
            setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
            setInteger(MediaFormat.KEY_FRAME_RATE, fps)
            setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
        }
        val v = MediaCodec.createEncoderByType(Formats.MIME_VP9)
        v.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        surface = v.createInputSurface()
        video = v
        if (audio) try {
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, audioBitrate.coerceIn(32_000, 256_000))
            }
            val s = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
            s.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val chMask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val min = AudioRecord.getMinBufferSize(RATE, chMask, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(audioSource, RATE, chMask, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, RATE * channels / 5))
            check(r.state == AudioRecord.STATE_INITIALIZED) { "the microphone can't be opened" }
            mic?.let { r.preferredDevice = it }
            sound = s
            record = r
            withSound = true
        } catch (e: Exception) {
            Log.w(TAG, "no sound in the WebM clip: $e")
            sound?.release()
            sound = null
            record?.release()
            record = null
        }
        muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
    }

    fun start() {
        running = true
        val v = video ?: error("not prepared")
        v.start()
        sound?.start()
        record?.startRecording()
        videoThread = Thread({ drainVideo(v) }, "rm-webm-video").apply { start() }
        sound?.let { s -> soundThread = Thread({ soundLoop(s) }, "rm-webm-sound").apply { start() } }
    }

    fun pause() {
        if (paused) return
        pausedAtUs = System.nanoTime() / 1000
        paused = true
    }

    fun resume() {
        if (!paused) return
        pauseOffsetUs += System.nanoTime() / 1000 - pausedAtUs
        paused = false
    }

    /** The loudest sample since the last call (0..32767), for the meters. */
    fun maxAmplitude(): Int = amplitude.also { amplitude = 0 }

    /** Ends the clip: the encoders finish, the file is closed. Throws if nothing was written. */
    fun stop() {
        running = false
        try {
            video?.signalEndOfInputStream()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "end of the video stream: $e")
        }
        videoThread?.join(3000)
        soundThread?.join(3000)
        synchronized(lock) {
            val m = muxer
            check(started && m != null) { "no frame reached the WebM clip" }
            m.stop()
        }
    }

    fun release() {
        running = false
        try { record?.stop() } catch (_: Exception) { }
        record?.release()
        record = null
        for (c in listOf(video, sound)) {
            try { c?.stop() } catch (_: Exception) { }
            c?.release()
        }
        video = null
        sound = null
        surface?.release()
        surface = null
        try { muxer?.release() } catch (_: Exception) { }
        muxer = null
    }

    private fun drainVideo(v: MediaCodec) {
        val info = MediaCodec.BufferInfo()
        while (true) {
            val i = try {
                v.dequeueOutputBuffer(info, 10_000)
            } catch (e: IllegalStateException) {
                return
            }
            when {
                i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> addTrack(true, v.outputFormat)
                i >= 0 -> {
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                        v.getOutputBuffer(i)?.let { write(true, it, info) }
                    v.releaseOutputBuffer(i, false)
                    if (eos) return
                }
                !running && i == MediaCodec.INFO_TRY_AGAIN_LATER -> Unit   // waits for the end of stream
            }
        }
    }

    private fun soundLoop(s: MediaCodec) {
        val r = record ?: return
        val buf = ShortArray(RATE * channels / 50)   // 20 ms
        var samples = 0L
        var startUs = -1L
        val info = MediaCodec.BufferInfo()
        var ended = false
        while (!ended) {
            if (running) {
                val n = r.read(buf, 0, buf.size)
                if (n > 0) {
                    if (startUs < 0) startUs = System.nanoTime() / 1000
                    var peak = 0
                    for (k in 0 until n) { val a = kotlin.math.abs(buf[k].toInt()); if (a > peak) peak = a }
                    if (peak > amplitude) amplitude = peak
                    val pts = startUs + samples * 1_000_000L / (RATE.toLong() * channels)
                    samples += n
                    if (!paused) {
                        val ii = s.dequeueInputBuffer(10_000)
                        if (ii >= 0) {
                            val ib = s.getInputBuffer(ii) ?: continue
                            ib.clear()
                            val bytes = minOf(n * 2, ib.capacity())
                            ib.asShortBuffer().put(buf, 0, bytes / 2)
                            s.queueInputBuffer(ii, 0, bytes, pts, 0)
                        }
                    }
                }
            } else {
                val ii = s.dequeueInputBuffer(10_000)
                if (ii >= 0) {
                    s.queueInputBuffer(ii, 0, 0, System.nanoTime() / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    ended = true
                }
            }
            drainSound(s, info)
        }
        val t0 = System.currentTimeMillis()
        while (System.currentTimeMillis() - t0 < 1000 && !drainSound(s, info)) Thread.sleep(5)
    }

    /** Takes what the Opus encoder has; true at its end of stream. */
    private fun drainSound(s: MediaCodec, info: MediaCodec.BufferInfo): Boolean {
        while (true) {
            val o = s.dequeueOutputBuffer(info, 0)
            when {
                o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> addTrack(false, s.outputFormat)
                o >= 0 -> {
                    val eos = info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0)
                        s.getOutputBuffer(o)?.let { write(false, it, info) }
                    s.releaseOutputBuffer(o, false)
                    if (eos) return true
                }
                else -> return false
            }
        }
    }

    private fun addTrack(isVideo: Boolean, f: MediaFormat) = synchronized(lock) {
        val m = muxer ?: return@synchronized
        if (isVideo) videoTrack = m.addTrack(f) else soundTrack = m.addTrack(f)
        if (videoTrack >= 0 && (sound == null || soundTrack >= 0) && !started) {
            m.start()
            started = true
            for ((v, b, i) in waiting) m.writeSampleData(if (v) videoTrack else soundTrack, ByteBuffer.wrap(b), i)
            waiting.clear()
        }
    }

    /** Writes a sample with the pause left out and the clip starting at its first picture. */
    private fun write(isVideo: Boolean, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        val t = WebmTiming.place(info.presentationTimeUs, isVideo, baseUs, pauseOffsetUs, paused) ?: return
        if (isVideo && baseUs < 0) baseUs = info.presentationTimeUs
        val out = MediaCodec.BufferInfo().apply { set(0, info.size, if (baseUs < 0) 0 else t.coerceAtLeast(0), info.flags) }
        data.position(info.offset)
        data.limit(info.offset + info.size)
        synchronized(lock) {
            val m = muxer ?: return
            if (!started) {
                val b = ByteArray(info.size)
                data.get(b)
                waiting += Triple(isVideo, b, out)
                return
            }
            m.writeSampleData(if (isVideo) videoTrack else soundTrack, data, out)
        }
    }

    companion object {
        private const val TAG = "WebmWriter"
        /** WebM's sound is Opus, which works at 48 kHz. */
        const val RATE = 48000
    }
}

/** Where a sample lands in the clip (#299). Pure; unit-tested. */
object WebmTiming {
    /** The clip time (µs) of a sample at [ptsUs]: from the first picture ([baseUs], -1 before it;
     *  sound before it is dropped), less the time paused so far ([pauseOffsetUs]); null for a
     *  sample to drop (sound before the first picture, anything while [paused]). */
    fun place(ptsUs: Long, isVideo: Boolean, baseUs: Long, pauseOffsetUs: Long, paused: Boolean): Long? = when {
        paused -> null
        baseUs < 0 -> if (isVideo) 0L else null
        ptsUs - pauseOffsetUs < baseUs -> if (isVideo) null else null
        else -> ptsUs - pauseOffsetUs - baseUs
    }
}
