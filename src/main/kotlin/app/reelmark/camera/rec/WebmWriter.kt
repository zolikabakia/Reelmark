package app.reelmark.camera.rec

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.SystemClock
import android.util.Log
import android.view.Surface
import java.io.FileDescriptor
import java.nio.ByteBuffer

/** A VP9 clip in WebM (1.1.0, #299): Android's MediaRecorder has no VP9 encoder, so Reelmark writes
 *  these itself. The GPU pipeline draws into the VP9 encoder's input surface as it does into
 *  MediaRecorder's; the sound is recorded with AudioRecord and encoded as Opus (WebM's sound;
 *  none when the phone has no Opus encoder); MediaMuxer writes the WebM file. Pause leaves its
 *  time out of the clip. One take, no roll-over and no proxy; it stops, saved, near the free
 *  space or [maxBytes] (#393), telling [onFull] why.
 *
 *  1.1.1 (review cycle 17): pauses are time ranges on the frames' own clock, so a frame drawn
 *  before a pause and handed out during it is kept, one drawn during it is dropped, and the times
 *  never go back (#388); a stop never writes to a stopped muxer and no loop can kill the app (#389);
 *  a microphone that never delivers costs the sound, not the take (#390); the sound is timed by
 *  AudioRecord's own clock and put on the picture's clock (#391); a failed set-up releases the
 *  encoder (#392). */
class WebmWriter(private val fd: FileDescriptor, private val w: Int, private val h: Int, private val fps: Int,
                 private val bitrate: Int, private val audio: Boolean, private val audioSource: Int, private val channels: Int,
                 private val audioBitrate: Int, private val mic: AudioDeviceInfo?,
                 private val maxBytes: Long = Long.MAX_VALUE, private val onFull: (String) -> Unit = {},
                 private val failConfigureForTest: Boolean = false, private val failWriteAtForTest: Int = 0,
                 private val failStopForTest: Boolean = false) {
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
    /** No sample is written any more: the muxer is stopping or stopped (#389). */
    private var closed = false
    private val waiting = ArrayList<Triple<Boolean, ByteArray, MediaCodec.BufferInfo>>()
    /** When the first sample waited for the muxer (monotonic µs), -1 for none (#390). */
    private var waitingSinceUs = -1L
    @Volatile private var running = false
    /** The sound goes into the clip (false once the microphone gave nothing in time, #390). */
    @Volatile private var soundOn = false
    private val pauses = WebmTiming.Pauses()
    /** Picture clock minus monotonic clock, µs: 0, or the boot clock's lead where the camera stamps
     *  frames on it (#391); worked out at the first picture. */
    @Volatile private var clockOffsetUs = 0L
    @Volatile private var baseUs = -1L
    private var lastVideoUs = -1L
    private var lastSoundUs = -1L
    private var bytes = 0L
    @Volatile private var fullSaid = false
    /** A write failed (storage full): the file is kept as written (#400). */
    @Volatile private var writeFailed = false
    private var writes = 0
    /** The sound's own timeline (#388, #398, #399). */
    private val timeline = WebmTiming.SoundTimeline(RATE, channels)
    private var videoThread: Thread? = null
    private var soundThread: Thread? = null

    /** The sound's work left (1.3.4, #518): blocks queued or being put in at the stop; with [soundPath]'s silence owed. */
    @Volatile private var soundBacklog = 0

    /** The take's sound path, for the stop's wait to read the silence still to go in (1.3.5, #523). */
    @Volatile private var soundPath: WebmTiming.SoundPath? = null
    /** Whether the clip has its sound (an Opus encoder was found). */
    var withSound = false
        private set

    @SuppressLint("MissingPermission")   // RECORD_AUDIO is asked for before any take
    fun prepare() {
        try {
            val vf = MediaFormat.createVideoFormat(Formats.MIME_VP9, w, h).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }
            // kept at once, so a failed set-up below still releases it (#392)
            val v = MediaCodec.createEncoderByType(Formats.MIME_VP9)
            video = v
            check(!failConfigureForTest) { "VP9 set-up failure requested for a test (#392)" }
            v.configure(vf, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            surface = v.createInputSurface()
        } catch (e: Exception) {
            Log.w(TAG, "VP9 encoder set-up failed: $e; the encoder is released (#392)")
            release()
            throw e
        }
        if (audio) try {
            val af = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_OPUS, RATE, channels).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, audioBitrate.coerceIn(32_000, 256_000))
            }
            val s = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_OPUS)
            sound = s
            s.configure(af, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val chMask = if (channels == 2) AudioFormat.CHANNEL_IN_STEREO else AudioFormat.CHANNEL_IN_MONO
            val min = AudioRecord.getMinBufferSize(RATE, chMask, AudioFormat.ENCODING_PCM_16BIT)
            val r = AudioRecord(audioSource, RATE, chMask, AudioFormat.ENCODING_PCM_16BIT, maxOf(min * 2, RATE * channels / 5))
            record = r
            check(r.state == AudioRecord.STATE_INITIALIZED) { "the microphone can't be opened" }
            mic?.let { r.preferredDevice = it }
            withSound = true
        } catch (e: Exception) {
            Log.w(TAG, "no sound in the WebM clip: $e")
            dropSoundCodec()
        }
        try {
            muxer = MediaMuxer(fd, MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
        } catch (e: Exception) {
            release()
            throw e
        }
    }

    private fun dropSoundCodec() {
        try { sound?.release() } catch (_: Exception) { }
        sound = null
        try { record?.release() } catch (_: Exception) { }
        record = null
        withSound = false
    }

    fun start() {
        running = true
        val v = video ?: error("not prepared")
        v.start()
        val s = sound
        val r = record
        if (s != null && r != null) {
            try {
                s.start()
                r.startRecording()
                // a microphone another app holds never starts: no sound, but the take goes on (#390)
                check(r.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "the microphone didn't start (another app may hold it)" }
                soundOn = true
            } catch (e: Exception) {
                Log.w(TAG, "no sound in this WebM take: $e (#390)")
                soundOn = false
            }
        }
        videoThread = Thread({ guarded("video") { drainVideo(v) } }, "rm-webm-video").apply { start() }
        if (soundOn && s != null) soundThread = Thread({ guarded("sound") { soundLoop(s) } }, "rm-webm-sound").apply { start() }
    }

    /** A loop that may meet a stopped codec ends quietly instead of killing the app (#389). */
    private fun guarded(what: String, body: () -> Unit) {
        try {
            body()
        } catch (e: InterruptedException) {
            // released while it waited
        } catch (e: RuntimeException) {
            Log.w(TAG, "WebM $what loop ended: $e (#389)")
        }
    }

    /** Pauses on the monotonic clock: frames stamped from now until the resume are left out. */
    fun pause() = pauses.pause(System.nanoTime() / 1000)

    fun resume() {
        // the first frame after the pause is a key frame: it refers to nothing left out (#397)
        try {
            video?.setParameters(android.os.Bundle().apply { putInt(MediaCodec.PARAMETER_KEY_REQUEST_SYNC_FRAME, 0) })
        } catch (e: RuntimeException) {
            Log.w(TAG, "key frame request after the pause: $e")
        }
        pauses.resume(System.nanoTime() / 1000)
    }

    /** The sound's level since the meter last read it, added and taken as one (1.1.6, #457). */
    private val level = WebmTiming.LevelSum()

    /** The loudest sample since the last call (0..32768), for the meters. */
    fun maxAmplitude(): Int = level.takePeak()

    /** The sound's peak and rms (0..1) since the last call (#431): the take's VU meter averages the
     *  real level, as the idle meter does; how much sound that was, in ms (1.1.8, #472: 0 for a poll
     *  that came before any new sound, which the meter skips instead of reading silence); and whether
     *  the sound is still on (1: yes, 0: the microphone stopped and the take goes on without it,
     *  1.2.2, #477: the meter then falls instead of freezing on its last level). */
    fun levels(): DoubleArray = level.take().let {
        // and (1.3.0, #499) the newest sample's capture time and the time it was read, ns (-1: none), for the
        // meter's chain from the sound to the screen
        doubleArrayOf(it[0], it[1], it[2] / maxOf(1, channels) * 1000.0 / RATE, if (soundOn) 1.0 else 0.0, it[3], it[4])
    }

    /** Ends the clip: the encoders finish, the file is closed. Throws if nothing was written. */
    fun stop() {
        timeline.endHold()   // no more waiting for the microphone's clock (#424)
        running = false
        try {
            video?.signalEndOfInputStream()
        } catch (e: IllegalStateException) {
            Log.w(TAG, "end of the video stream: $e")
        }
        // a slow flush (4K VP9) gets its time; nothing is written once the muxer is closed below
        videoThread?.join(8000)
        // as long as the sound's work left needs (1.3.4, #518: a fixed 3 s could end while a lagging encoder still put
        // in a full queue and the silence owed, which was then lost when the file closed)
        // the work left read as it goes, the silence owed included (1.3.5, #523: it wasn't updated during the last settle)
        val left = { soundBacklog + (soundPath?.owedChunks() ?: 0) }
        if (!WebmTiming.joinSound(soundThread, left))
            Log.w(TAG, "WebM sound: no progress or still working at the stop's limit, ${left()} items left (#518, #523)")
        synchronized(lock) {
            // stopped before the sound's format came: the pictures are kept, without sound (#401)
            if (!started && !closed) startIf(WebmTiming.muxerStart(videoTrack, soundOn, soundTrack, 0L, stopping = true))
            // what waited for the microphone's clock goes in as it is (#424)
            if (heldSound.isNotEmpty() && started && !closed) flushHeldSound()
            closed = true
            // debug builds (1.3.2, #510): where the picture and the sound end on the clip's timeline
            if (net.sourceforge.opencamera.BuildConfig.DEBUG)
                Log.i(TAG, "WebM end: the picture to ${lastVideoUs / 1000} ms, the sound to ${lastSoundUs / 1000} ms (#510)")
            val m = muxer
            check(started && m != null) { "no frame reached the WebM clip" }
            try {
                m.stop()
                // a debug hook (#428): the end reported as failed, as MediaMuxer.stop() throws. A
                // real write failure at the end can't be made safely: with the muxer's own
                // descriptor made read-only, Android 15's native WebM writer aborted the whole app
                // (a ubsan overflow in its end) instead of throwing, so the free-space guard,
                // which stops a take well before the disk is full (#252), is the real protection
                if (failStopForTest) throw IllegalStateException("test hook (#428): the muxer's end failed")
            } catch (e: RuntimeException) {
                // whatever the cause (a full disk may show only now), a take that holds pictures is
                // kept as written (#400, #428); only an empty one counts as failed
                if (!WebmTiming.keepAfterStopFailure(bytes, writeFailed)) throw e
                Log.w(TAG, "WebM end failed: $e; the file is kept as written ($bytes bytes, #428)")
            }
        }
    }

    fun release() {
        running = false
        synchronized(lock) { closed = true }
        // the loops end before their codecs go (#389)
        for (t in listOfNotNull(videoThread, soundThread)) {
            t.interrupt()
            try { t.join(2000) } catch (_: InterruptedException) { }
        }
        try { record?.stop() } catch (_: Exception) { }
        try { record?.release() } catch (_: Exception) { }
        record = null
        for (c in listOf(video, sound)) {
            try { c?.stop() } catch (_: Exception) { }
            try { c?.release() } catch (_: Exception) { }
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
            checkWaiting()
        }
    }

    /** One block read from the microphone (1.3.0, #499): its samples, how many, the monotonic time of its first
     *  sample (us), the microphone's frame 0 time where known (ns, else -1) and its first frame's number. */
    private class Block(val data: ShortArray, val n: Int, val monoUs: Long, val anchorNs: Long, val firstFrame: Long)

    /** The sound (1.3.0, #499): a reader thread reads the microphone as fast as it gives, meters each 10 ms block
     *  at once and hands it on; this thread encodes. 1.2.x read and encoded on one thread: when the encoder made
     *  it wait, the microphone's buffer stayed full and every read (and the meter) came ~165 ms late. */
    private fun soundLoop(s: MediaCodec) {
        val r = record ?: return
        // bounded (1.3.2, #510) and never waited on (1.3.3, #513): a reader ahead of a lagging encoder drops the
        // oldest block, whose time the encoder fills with silence; 1.3.2's reader waited for room, freezing the meter
        val blocks = java.util.concurrent.LinkedBlockingQueue<Block>(WebmTiming.SOUND_QUEUE_BLOCKS)
        val reading = java.util.concurrent.atomic.AtomicBoolean(true)
        val reader = Thread({ guarded("sound reader") { readLoop(r, blocks, reading) } }, "rm-webm-read")
        reader.priority = Thread.MAX_PRIORITY
        reader.start()
        val stopReader = {
            reading.set(false)
            reader.join(500)
        }
        try {
            encodeLoop(s, blocks, stopReader)
        } finally {
            stopReader()
        }
    }

    /** Reads and meters the microphone until the take ends or the sound stops (1.3.0, #499). */
    private fun readLoop(r: AudioRecord, blocks: java.util.concurrent.LinkedBlockingQueue<Block>, reading: java.util.concurrent.atomic.AtomicBoolean) {
        val len = RATE * channels / 100   // 10 ms
        var frames = 0L
        var anchorNs = -1L   // the monotonic time of the microphone's frame 0 (#391)
        val ts = AudioTimestamp()
        var emptySinceMs = -1L
        var dropped = 0
        while (reading.get() && running && soundOn) {
            val buf = ShortArray(len)
            val n = r.read(buf, 0, buf.size)
            if (n > 0) {
                val readNs = System.nanoTime()
                emptySinceMs = -1L
                var peak = 0
                var sq = 0.0
                for (k in 0 until n) {
                    val a = kotlin.math.abs(buf[k].toInt())
                    if (a > peak) peak = a
                    val v = a / 32768.0
                    sq += v * v
                }
                val first = frames
                frames += n / channels
                // the microphone's own clock where it gives it, else the read's end less its length
                if (anchorNs < 0 && r.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS)
                    anchorNs = ts.nanoTime - ts.framePosition * 1_000_000_000L / RATE
                val monoUs = if (anchorNs >= 0) (anchorNs + first * 1_000_000_000L / RATE) / 1000
                else readNs / 1000 - (n / channels) * 1_000_000L / RATE
                val endUs = monoUs + (n / channels) * 1_000_000L / RATE
                level.add(peak, sq, n.toLong(), endUs * 1000, readNs)
                noteReadLag(endUs)
                // never waits (1.3.3, #513): the microphone is read on time whatever the encoder does
                dropped += WebmTiming.offerDropOldest(blocks, Block(buf, n, monoUs, anchorNs, first))
            } else {
                // nothing came: wait a little, and after 2 s drop the sound, not the take (#390)
                val now = SystemClock.uptimeMillis()
                if (emptySinceMs < 0) emptySinceMs = now
                if (now - emptySinceMs > 2000) {
                    Log.w(TAG, "the microphone gave nothing for 2 s: the take goes on without sound (#390)")
                    soundOn = false
                }
                Thread.sleep(5)
            }
        }
        if (dropped > 0) Log.w(TAG, "WebM sound: the encoder fell behind; $dropped blocks of 10 ms were dropped, their time kept as silence (#513)")
    }

    /** Encodes the blocks read, on the take's sound timeline, until the end of stream; at the stop, [stopReader]
     *  returns once the reader can queue nothing more. */
    private fun encodeLoop(s: MediaCodec, blocks: java.util.concurrent.LinkedBlockingQueue<Block>, stopReader: () -> Unit) {
        val info = MediaCodec.BufferInfo()
        var ended = false
        val startMs = SystemClock.uptimeMillis()
        var anchored = false
        var framesSeen = 0L
        // The sound's own timeline (#388): its start, then only the samples really queued, so a
        // pause (whose samples are never queued) drops out of it. The Opus encoder numbers its
        // output by counting samples from its first input, so any gap left in the input times
        // would be lost there and the sound after a pause would land in the pause's place.
        val silence = ShortArray(RATE * channels / 50)
        fun begin(us: Long, fallback: Boolean, micFrame: Long) {
            if (!timeline.begin(us, fallback, micFrame)) return
            // one silent buffer just before, so the encoder gives its format (and the muxer can
            // start) at once, whether or not the take is paused then (#390)
            queueSound(s, silence, 0, silence.size, us - 20_000)
        }
        var drained = false
        // every frame the microphone gave outside a pause goes in, in its place (1.3.4, #517): the frames of blocks the
        // reader dropped (1.3.3, #513) and any the encoder refused are owed and put in as silence before the next sound,
        // and only what really went in moves the timeline. 1.3.3 counted refused silence as done and lost a refused block
        // without counting it, so the sound after a lag landed early.
        // the encoder's output taken whenever it turns input away and between chunks of silence (1.3.5, #521: a full
        // output holds a MediaCodec's input back, so three refusals ended a long silence and the sound after it went in
        // as silence too, or the end was cut); a stretch of sound going in as silence is logged (1.3.5, #522)
        val path = WebmTiming.SoundPath(channels, RATE, drain = { drainSound(s, info) }, note = { Log.w(TAG, it) }) { pauses.inside(it) }
        soundPath = path
        val enc: (ShortArray, Int, Int) -> Int = { buf, off, n ->
            val q = queueSound(s, buf, off, n, timeline.nextPtsUs())
            timeline.queued(q)
            q
        }
        fun handle(b: Block) {
            framesSeen = b.firstFrame + b.n / channels
            // a start timed on the fallback clock is corrected once the microphone's clock is known (#399)
            if (!anchored && b.anchorNs >= 0) {
                anchored = true
                timeline.anchor(b.anchorNs)
            }
            begin(b.monoUs, b.anchorNs < 0, b.firstFrame)
            path.block(b.data, b.n, b.firstFrame, b.monoUs, enc)
        }
        while (!ended && soundOn) {
            soundBacklog = blocks.size
            if (running) {
                val b = blocks.poll(20, java.util.concurrent.TimeUnit.MILLISECONDS)
                if (b != null) handle(b)
                else if (SystemClock.uptimeMillis() - startMs > 200) {
                    // a microphone slow to start: the timeline (and the encoder's format) from now
                    begin(System.nanoTime() / 1000, true, framesSeen)
                }
            } else {
                // the take stops: every block already read goes in before the end of stream (1.3.2, #510: it was
                // dropped when the encoder had lagged, clipping the sound's end), taken once the reader has stopped
                // (1.3.3, #513: 1.3.2 drained while it could still queue a block, which then came after the end)
                if (!drained) {
                    drained = true
                    val rest = WebmTiming.finishSound(stopReader, blocks)
                    rest.forEachIndexed { i, b ->
                        soundBacklog = rest.size - i
                        handle(b)
                        drainSound(s, info)
                    }
                    path.end(enc)   // the silence still owed, so the sound runs to its last frame (#517)
                    soundBacklog = 0
                    if (rest.isNotEmpty()) Log.i(TAG, "WebM sound: ${rest.size} blocks still queued at the stop went in before the end (#510)")
                    if (path.feed.filledFrames > 0 || path.feed.owedFrames > 0)
                        Log.w(TAG, "WebM sound: ${path.feed.filledFrames * 1000 / RATE} ms dropped or refused went in as silence in place" +
                                (if (path.feed.owedFrames > 0) ", ${path.feed.owedFrames * 1000 / RATE} ms couldn't go in at the end" else "") + " (#517)")
                }
                // the end of stream, given its own deadline (1.4.0, #525: an encoder that never gave an input buffer
                // kept this loop spinning after the stop's wait had given up, until release() interrupted it)
                val queued = WebmTiming.queueEnd({
                    val ii = s.dequeueInputBuffer(10_000)
                    if (ii >= 0) s.queueInputBuffer(ii, 0, 0, System.nanoTime() / 1000, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    ii >= 0
                }, { drainSound(s, info) }, { SystemClock.uptimeMillis() })
                if (!queued) Log.w(TAG, "WebM sound: the encoder took no end of stream in ${WebmTiming.END_LIMIT_MS} ms; the sound ends where it is (#525)")
                ended = true
            }
            drainSound(s, info)
        }
        val t0 = System.currentTimeMillis()
        while (soundOn && System.currentTimeMillis() - t0 < 1000 && !drainSound(s, info)) Thread.sleep(5)
    }

    private var lagSince = 0L
    private var lagSum = 0L
    private var lagMax = 0L
    private var lagN = 0

    /** Sound packets held for the microphone's clock (#424): bytes, time, flags. */
    private val heldSound = ArrayList<Triple<ByteArray, Long, Int>>()

    private fun flushHeldSound() {
        val held = ArrayList(heldSound)
        heldSound.clear()
        val info = MediaCodec.BufferInfo()
        for ((b, pts, flags) in held) {
            info.set(0, b.size, pts, flags)
            write(false, ByteBuffer.wrap(b), info)
        }
    }

    /** Debug builds: how far behind the microphone the sound is read (its last sample's time
     *  [endUs] against now), logged every 5 s for the phone run (#417). */
    private fun noteReadLag(endUs: Long) {
        if (!net.sourceforge.opencamera.BuildConfig.DEBUG) return
        val now = System.nanoTime() / 1000
        val lag = (now - endUs).coerceAtLeast(0)
        lagSum += lag
        lagN++
        if (lag > lagMax) lagMax = lag
        if (lagSince == 0L) lagSince = now
        if (now - lagSince > 5_000_000L) {
            Log.i(TAG, "WebM sound read lag: ${lagSum / lagN / 1000} ms on average, the longest ${lagMax / 1000} ms ($lagN reads, #417)")
            lagSince = now
            lagSum = 0
            lagMax = 0
            lagN = 0
        }
    }

    /** Queues [n] samples of [buf] from [off] at [ptsUs]; returns how many really went in (0 when the encoder
     *  had no room in time, fewer when its buffer is smaller, always whole frames: 1.3.4) (#398). */
    private fun queueSound(s: MediaCodec, buf: ShortArray, off: Int, n: Int, ptsUs: Long): Int {
        val ii = s.dequeueInputBuffer(10_000)
        if (ii < 0) return 0
        val ib = s.getInputBuffer(ii) ?: return 0
        ib.clear()
        val frameBytes = 2 * channels
        val bytesIn = minOf(n * 2, ib.capacity()) / frameBytes * frameBytes
        ib.asShortBuffer().put(buf, off, bytesIn / 2)
        s.queueInputBuffer(ii, 0, bytesIn, ptsUs, 0)
        return bytesIn / 2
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
        if (closed || started) return@synchronized
        if (isVideo) videoTrack = m.addTrack(f) else if (soundOn) soundTrack = m.addTrack(f)
        startIf(WebmTiming.muxerStart(videoTrack, soundOn, soundTrack, 0L))
    }

    /** The muxer waits for the sound's format no longer than [WebmTiming.WAIT_US] (#390). */
    private fun checkWaiting() = synchronized(lock) {
        if (started || closed || waitingSinceUs < 0) return@synchronized
        startIf(WebmTiming.muxerStart(videoTrack, soundOn, soundTrack, System.nanoTime() / 1000 - waitingSinceUs))
    }

    /** Under the lock. */
    private fun startIf(d: WebmTiming.Start) {
        val m = muxer ?: return
        if (d == WebmTiming.Start.WAIT) return
        if (d == WebmTiming.Start.VIDEO_ONLY && soundOn) {
            soundOn = false
            Log.w(TAG, "the sound's format never came: the WebM take goes on without sound (#390)")
        }
        m.start()
        started = true
        for ((v, b, i) in waiting)
            if (v || soundTrack >= 0) m.writeSampleData(if (v) videoTrack else soundTrack, ByteBuffer.wrap(b), i)
        waiting.clear()
    }

    /** Writes a sample on the clip's time: from its first picture, the pauses left out (#388). */
    private fun write(isVideo: Boolean, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        if (!isVideo && !soundOn) return
        val nowUs = System.nanoTime() / 1000
        if (isVideo && baseUs < 0) {
            // the picture's clock: the camera stamps frames on the monotonic or the boot clock (#391)
            clockOffsetUs = WebmTiming.clockOffset(info.presentationTimeUs, nowUs, SystemClock.elapsedRealtimeNanos() / 1000)
        }
        // the picture on the monotonic clock, where the pauses are; the sound on its own timeline
        // with the pauses already out of it (#388)
        val placed = if (isVideo) {
            val mono = info.presentationTimeUs - clockOffsetUs
            if (pauses.inside(mono)) return
            if (baseUs < 0) baseUs = mono
            WebmTiming.place(mono, true, baseUs, pauses) ?: return
        } else {
            // the sound waits (at most 150 ms) for the microphone's clock, so every packet gets the
            // same correction and none are squeezed against the ones before (#424)
            if (timeline.holding(nowUs)) {
                val b = ByteArray(info.size)
                data.position(info.offset)
                data.limit(info.offset + info.size)
                data.get(b)
                heldSound += Triple(b, info.presentationTimeUs, info.flags)
                return
            }
            if (heldSound.isNotEmpty()) flushHeldSound()
            WebmTiming.placeSound(info.presentationTimeUs + timeline.correctionUs, baseUs, pauses) ?: return
        }
        val out = MediaCodec.BufferInfo()
        data.position(info.offset)
        data.limit(info.offset + info.size)
        synchronized(lock) {
            if (closed) return   // the muxer is stopping (#389)
            val m = muxer ?: return
            // never back in time on a track (#388)
            val t = if (isVideo) WebmTiming.monotonic(placed, lastVideoUs).also { lastVideoUs = it }
            else WebmTiming.monotonic(placed, lastSoundUs).also { lastSoundUs = it }
            out.set(0, info.size, t, info.flags)
            if (!started) {
                val b = ByteArray(info.size)
                data.get(b)
                waiting += Triple(isVideo, b, out)
                if (waitingSinceUs < 0) waitingSinceUs = nowUs
                return
            }
            try {
                if (failWriteAtForTest > 0 && ++writes == failWriteAtForTest) throw IllegalStateException("write failure requested for a test (#400)")
                m.writeSampleData(if (isVideo) videoTrack else soundTrack, data, out)
                bytes += info.size
            } catch (e: RuntimeException) {
                // a full disk: nothing more is written; the take is stopped and saved (#393, #400)
                writeFailed = true
                closed = true
                Log.w(TAG, "WebM write failed: $e (#393)")
                full("The storage is full: the take was saved and stopped")
                return
            }
        }
        if (WebmTiming.overLimit(bytes, maxBytes)) full("The storage is nearly full: the take was saved and stopped")
    }

    private fun full(why: String) {
        if (fullSaid) return
        fullSaid = true
        onFull(why)
    }

    companion object {
        private const val TAG = "WebmWriter"
        /** WebM's sound is Opus, which works at 48 kHz. */
        const val RATE = 48000
    }
}

/** Where a sample lands in a WebM clip (#299, 1.1.1: #388-#393). Pure; unit-tested. */
object WebmTiming {
    /** How long the muxer waits for the sound's format before it starts with the picture alone (#390). */
    const val WAIT_US = 2_000_000L

    /** The pauses of a take as time ranges on the monotonic clock (µs), so each sample is judged by
     *  its own time, not by when it leaves the encoder (#388). Any thread. */
    class Pauses {
        private val ranges = ArrayList<LongArray>()   // [start, end), end = MAX while paused

        @Synchronized
        fun pause(nowUs: Long) {
            if (ranges.lastOrNull()?.get(1) == Long.MAX_VALUE) return
            ranges += longArrayOf(nowUs, Long.MAX_VALUE)
        }

        @Synchronized
        fun resume(nowUs: Long) {
            val r = ranges.lastOrNull() ?: return
            if (r[1] == Long.MAX_VALUE) r[1] = nowUs
        }

        /** A sample at [us] falls in a pause (left out). */
        @Synchronized
        fun inside(us: Long): Boolean = ranges.any { us >= it[0] && us < it[1] }

        /** The paused time between [fromUs] and [us]: the pauses that ended by [us]. */
        @Synchronized
        fun before(fromUs: Long, us: Long): Long = ranges.filter { it[1] <= us && it[0] >= fromUs }.sumOf { it[1] - it[0] }
    }

    /** The clip time (µs) of a sample at [ptsUs] (monotonic): from the first picture ([baseUs], -1
     *  before it; sound before it is dropped), less the pauses that ended before it; null for a
     *  sample to drop (sound before the first picture, anything in a pause). */
    fun place(ptsUs: Long, isVideo: Boolean, baseUs: Long, pauses: Pauses): Long? = when {
        pauses.inside(ptsUs) -> null
        baseUs < 0 -> if (isVideo) 0L else null
        ptsUs < baseUs -> null
        else -> ptsUs - baseUs - pauses.before(baseUs, ptsUs)
    }

    /** The clip time (µs) of a sound sample at [soundUs] on the sound's own timeline (monotonic at
     *  its start, the paused samples left out): measured from the first picture [baseUs] with the
     *  pauses before it left out the same way; null before the first picture (#388). */
    fun placeSound(soundUs: Long, baseUs: Long, pauses: Pauses): Long? {
        if (baseUs < 0) return null
        val t = soundUs - (baseUs - pauses.before(Long.MIN_VALUE, baseUs))
        return if (t < 0) null else t
    }

    /** A track's times never go back: [t], or just after the last one written ([last], -1 none). */
    fun monotonic(t: Long, last: Long): Long = if (last >= 0 && t <= last) last + 1 else t

    /** The picture clock's lead over the monotonic clock (#391): 0 when the first picture's stamp
     *  [ptsUs] is nearer the monotonic time [monoUs] than the boot time [bootUs], else the boot
     *  clock's lead (the camera stamps on the boot clock: SENSOR_INFO_TIMESTAMP_SOURCE REALTIME). */
    fun clockOffset(ptsUs: Long, monoUs: Long, bootUs: Long): Long =
            if (kotlin.math.abs(ptsUs - bootUs) < kotlin.math.abs(ptsUs - monoUs)) bootUs - monoUs else 0L

    enum class Start { WAIT, WITH_SOUND, VIDEO_ONLY }

    /** Whether the muxer starts (#390): with the picture's track and the sound's when it records;
     *  with the picture alone once the sound's format has kept the samples waiting [WAIT_US], or
     *  when the take is [stopping] before the sound's format came (1.1.2, #401). */
    fun muxerStart(videoTrack: Int, soundOn: Boolean, soundTrack: Int, waitedUs: Long, stopping: Boolean = false): Start = when {
        videoTrack < 0 -> Start.WAIT
        stopping && soundTrack < 0 -> Start.VIDEO_ONLY
        !soundOn -> Start.WITH_SOUND.takeIf { soundTrack >= 0 } ?: Start.VIDEO_ONLY
        soundTrack >= 0 -> Start.WITH_SOUND
        waitedUs >= WAIT_US -> Start.VIDEO_ONLY
        else -> Start.WAIT
    }

    /** The sound's own timeline (#388): it starts at the microphone's first sample and runs on by
     *  the samples really queued (#398), so a pause, whose samples aren't queued, drops out of it and
     *  it matches the Opus encoder's own count. A start timed on the fallback clock (the microphone's
     *  clock not ready yet) is corrected when that clock arrives (#399). */
    class SoundTimeline(private val rate: Int, private val channels: Int) {
        var s0Us = -1L
            private set
        private var queuedFrames = 0L
        private var fromFallback = false
        private var firstFrame = 0L
        /** Added to every sound time: the corrected start less the fallback one. */
        @Volatile var correctionUs = 0L
            private set

        /** Starts the timeline at [us] (the microphone's frame [micFrame]); false if it has begun. */
        fun begin(us: Long, fallback: Boolean, micFrame: Long): Boolean {
            if (s0Us >= 0) return false
            s0Us = us
            fromFallback = fallback
            firstFrame = micFrame
            beganAtUs = us
            return true
        }

        private var beganAtUs = -1L
        @Volatile private var holdEnded = false

        /** Whether sound is held for the microphone's clock (#424): begun on the fallback clock,
         *  the clock not come yet, for at most [HOLD_US]. */
        fun holding(nowUs: Long): Boolean = fromFallback && !holdEnded && s0Us >= 0 && nowUs - beganAtUs < HOLD_US

        /** No more waiting (the take stops). */
        fun endHold() {
            holdEnded = true
        }

        /** The time of the next samples to queue. */
        fun nextPtsUs(): Long = s0Us + queuedFrames * 1_000_000L / rate

        /** [shorts] samples (all channels) really went into the encoder. */
        fun queued(shorts: Int) {
            queuedFrames += shorts / channels
        }

        /** The microphone's clock: its frame 0 was at [anchorNs] (monotonic). */
        fun anchor(anchorNs: Long) {
            if (!fromFallback || s0Us < 0) return
            correctionUs = (anchorNs + firstFrame * 1_000_000_000L / rate) / 1000 - s0Us
            fromFallback = false
        }
    }

    /** A WebM take's sound level between two meter reads (1.1.6, #457): the peak, the sum of squares
     *  and the sample count added and taken together, so a block added between the meter's read and
     *  its reset is never lost and the rms never mixes one block's squares with another's count (it
     *  read up to ~1.8 dB low). Unit-tested. */
    class LevelSum {
        private var peak = 0
        private var sumSq = 0.0
        private var n = 0L
        private var captureNs = -1L
        private var readNs = -1L

        /** A block: its peak, sum of squares and samples, and (1.3.0, #499) when its last sample was captured
         *  and when it was read (ns, monotonic; -1 unknown). */
        @Synchronized fun add(blockPeak: Int, blockSumSq: Double, samples: Long, capturedNs: Long = -1L, readAtNs: Long = -1L) {
            if (blockPeak > peak) peak = blockPeak
            sumSq += blockSumSq
            n += samples
            if (capturedNs >= 0) captureNs = capturedNs
            if (readAtNs >= 0) readNs = readAtNs
        }

        /** The peak (0..1), the rms (0..1), the sample count since the last take and the newest block's capture
         *  and read times (ns, -1 unknown); then empty. */
        @Synchronized fun take(): DoubleArray {
            // full scale 32768, as the rms and the idle meter (1.1.8, #464)
            val out = doubleArrayOf(peak / FULL_SCALE, app.reelmark.camera.AudioMeter.rmsOf(sumSq, n), n.toDouble(),
                    captureNs.toDouble(), readNs.toDouble())
            peak = 0
            sumSq = 0.0
            n = 0
            return out
        }

        /** The peak since the last take (0..32768), the rest kept. */
        @Synchronized fun takePeak(): Int = peak.also { peak = 0 }
    }

    /** The sound blocks (10 ms each) a take may hold between reading and encoding (1.3.2, #510): one second. */
    const val SOUND_QUEUE_BLOCKS = 100

    /** Puts [item] into [queue] at once, never waiting (1.3.3, #513: 1.3.2's reader waited for room, so the meter froze
     *  and the microphone's buffer overran): when it is full the oldest goes. How many went. Unit-tested. */
    fun <T> offerDropOldest(queue: java.util.Queue<T>, item: T): Int {
        var dropped = 0
        while (!queue.offer(item)) if (queue.poll() != null) dropped++
        return dropped
    }

    /** The sound still queued at a take's stop (1.3.3, #513): [stopReader] first (it returns once the reader can queue
     *  nothing more), then every block, oldest first, so none lands after the end of stream. Unit-tested. */
    fun <T> finishSound(stopReader: () -> Unit, queue: java.util.concurrent.BlockingQueue<T>): List<T> {
        stopReader()
        return drainForEnd(queue)
    }

    /** Puts sound into the encoder so that every frame keeps its place (1.3.4, #517). [enc] takes shorts from an offset
     *  and returns how many went in (whole frames; 0 when it had no room). What still doesn't go in after [tries]
     *  refusals in a row is owed, and owed frames go in as silence before anything after them, so a refused block or a
     *  refused stretch of silence never makes the sound after it land early. Unit-tested with a fake encoder. */
    class SoundFeed(private val channels: Int, private val chunkFrames: Int, private val tries: Int = 3,
                    private val drain: () -> Unit = {}, private val note: (String) -> Unit = {}) {
        private val silence = ShortArray(chunkFrames * channels)

        /** Frames still to go in (1.3.5, #523): what is owed and what the put under way hasn't put in yet, read by the
         *  stop's wait from another thread. */
        @Volatile var pendingFrames = 0L
            private set

        /** Frames that went in, sound and silence: where the sound is on its timeline. */
        var fedFrames = 0L
            private set

        // a stretch of sound going in as silence (1.3.5, #522): where it began on the timeline (-1: none), and how
        // much of the microphone's sound it has turned to silence
        private var stretchFrom = -1L
        private var stretchSound = 0L

        /** Frames that should be in the encoder by now and aren't. */
        var owedFrames = 0L
            private set

        /** Owed frames that went in as silence. */
        var filledFrames = 0L
            private set

        /** [frames] frames missing (blocks dropped before they were encoded): they go in as silence. */
        fun owe(frames: Long) {
            if (frames > 0) owedFrames += frames
        }

        /** [frames] frames of [data], after what is owed; if what is owed still can't go in, these are owed too. */
        fun feed(data: ShortArray, frames: Int, enc: (ShortArray, Int, Int) -> Int) {
            settle(enc)
            if (owedFrames > 0) {
                silenced(frames.toLong(), fedFrames + owedFrames)
                owedFrames += frames
                pendingFrames = owedFrames
                return
            }
            put(data, frames.toLong(), enc)
        }

        /** What is owed, as silence; a stretch of sound gone in as silence ends when nothing is owed any more. */
        fun settle(enc: (ShortArray, Int, Int) -> Int) {
            if (owedFrames <= 0) return
            val o = owedFrames
            owedFrames = 0
            put(null, o, enc)
            filledFrames += o - owedFrames
            if (owedFrames == 0L && stretchFrom >= 0) {
                note("WebM sound: the encoder caught up at ${ms(fedFrames)} ms: from ${ms(stretchFrom)} ms, ${ms(fedFrames - stretchFrom)} ms " +
                        "went in as silence, ${ms(stretchSound)} ms of it the microphone's sound (#522)")
                stretchFrom = -1L
                stretchSound = 0L
            }
        }

        /** At the stop: what is owed, and a stretch still under way said too (1.3.5, #522). */
        fun finish(enc: (ShortArray, Int, Int) -> Int) {
            settle(enc)
            if (stretchFrom >= 0) note("WebM sound: the encoder was still behind at the end: from ${ms(stretchFrom)} ms, " +
                    "${ms(stretchSound)} ms of the microphone's sound went in as silence, ${ms(owedFrames)} ms couldn't go in (#522)")
        }

        /** [frames] frames of the microphone's sound, from [at] on the timeline, are owed (so go in as silence). */
        private fun silenced(frames: Long, at: Long) {
            if (frames <= 0) return
            if (stretchFrom < 0) {
                stretchFrom = at
                note("WebM sound: the encoder is behind: the sound goes in as silence from ${ms(at)} ms (#522)")
            }
            stretchSound += frames
        }

        private fun ms(frames: Long): Long = frames * 20 / chunkFrames

        private fun put(data: ShortArray?, frames: Long, enc: (ShortArray, Int, Int) -> Int) {
            var done = 0L
            var refused = 0
            while (done < frames && refused < tries) {
                pendingFrames = owedFrames + frames - done
                val left = frames - done
                val shorts = if (data != null) enc(data, (done * channels).toInt(), (left * channels).toInt())
                else enc(silence, 0, minOf(left, chunkFrames.toLong()).toInt() * channels)
                val f = shorts / channels
                if (f <= 0) {
                    refused++
                    drain()   // a full output holds the input back: take it, then try again (1.3.5, #521)
                } else {
                    refused = 0
                    done += f
                    fedFrames += f
                    if (data == null) drain()   // between chunks of silence, so a long one never fills the output (#521)
                }
            }
            owedFrames += frames - done
            if (data != null) silenced(frames - done, fedFrames)
            pendingFrames = owedFrames
        }
    }

    /** One take's sound on its way to the encoder (1.3.4, #517), as the encoder thread runs it: the frames of blocks
     *  dropped before a block (outside pauses) owed as silence, then the block's own samples unless it falls in a
     *  pause. [paused] says whether a monotonic time (us) is inside a pause. Unit-tested with a fake encoder. */
    class SoundPath(private val channels: Int, private val rate: Int, drain: () -> Unit = {}, note: (String) -> Unit = {},
                    private val paused: (Long) -> Boolean) {
        private val chunk = rate / 50
        val gaps = SoundGaps()
        /** The silence notes, at most one a second (1.4.0, #524). */
        val notes = NoteLimiter(out = note)
        val feed = SoundFeed(channels, chunk, 3, drain) { notes.note(it) }

        fun block(data: ShortArray, n: Int, firstFrame: Long, monoUs: Long, enc: (ShortArray, Int, Int) -> Int) {
            val frames = n / channels
            val gap = gaps.before(firstFrame, frames.toLong())
            if (gap > 0) feed.owe(unpaused(gap, monoUs))
            if (!paused(monoUs)) feed.feed(data, frames, enc)
        }

        /** At the stop, after the last block: the silence still owed. */
        fun end(enc: (ShortArray, Int, Int) -> Int) {
            feed.finish(enc)
            notes.flush()
        }

        /** 20 ms chunks still to go in now, read as a settle goes (1.3.5, #523). */
        fun owedChunks(): Int = ((feed.pendingFrames + chunk - 1) / chunk).toInt()

        /** How many of the [frames] frames just before [beforeUs] fall outside a pause. */
        private fun unpaused(frames: Long, beforeUs: Long): Long {
            var left = frames
            var us = beforeUs - frames * 1_000_000L / rate
            var out = 0L
            while (left > 0) {
                val f = minOf(left, chunk.toLong())
                if (!paused(us)) out += f
                left -= f
                us += f * 1_000_000L / rate
            }
            return out
        }
    }

    /** The stop's wait for the sound thread (1.3.4, #518): [baseMs] plus [STOP_ITEM_MS] for each item of work left
     *  ([backlog]: blocks and 20 ms chunks of silence), lengthened only as the work left shrinks, and ended by [stallMs]
     *  with no progress (1.3.5, #523: 1.3.4 lengthened it for the work left alone, so a stuck thread with a stale
     *  backlog was waited on the whole [maxMs]); at most [maxMs] from the start. 1.3.3 waited 3 s whatever was left.
     *  True when the thread ended. Unit-tested. */
    fun joinSound(t: Thread?, backlog: () -> Int, baseMs: Long = 3000, maxMs: Long = 30_000, stallMs: Long = 3000): Boolean {
        if (t == null) return true
        val start = System.nanoTime()
        var left = backlog()
        var deadline = (baseMs + left * STOP_ITEM_MS).coerceAtMost(maxMs)
        var lastProgress = 0L
        while (t.isAlive) {
            val now = (System.nanoTime() - start) / 1_000_000
            val b = backlog()
            if (b < left) {
                left = b
                lastProgress = now
                deadline = maxOf(deadline, now + b * STOP_ITEM_MS).coerceAtMost(maxMs)
            }
            if (now - lastProgress >= stallMs) return false
            if (now >= deadline) return false
            t.join((deadline - now).coerceIn(1L, 50L))
        }
        return true
    }

    /** Lets at most one note through a [gapMs] (1.4.0, #524: an encoder that kept falling behind and catching up logged
     *  a start and an end for each stretch, possibly many lines a second): the next one let through says how many were
     *  held back meanwhile, and [flush] says the last one held back, with the count. [nowMs] is the clock. Unit-tested. */
    class NoteLimiter(private val gapMs: Long = 1000, private val nowMs: () -> Long = { System.nanoTime() / 1_000_000 },
                      private val out: (String) -> Unit) {
        private var last = Long.MIN_VALUE / 2
        private var held = 0
        private var lastHeld: String? = null

        fun note(s: String) {
            val t = nowMs()
            if (t - last >= gapMs) {
                out(if (held > 0) "$s (and $held more held back since the last, #524)" else s)
                held = 0
                lastHeld = null
                last = t
            } else {
                held++
                lastHeld = s
            }
        }

        /** The last note held back, with how many there were (at a take's end). */
        fun flush() {
            val s = lastHeld ?: return
            out(if (held > 1) "$s (the last of $held held back, #524)" else s)
            held = 0
            lastHeld = null
            last = nowMs()
        }
    }

    /** How long the end of stream waits for an input buffer (1.4.0, #525). */
    const val END_LIMIT_MS = 2000L

    /** Queues the end of stream: [tryQueue] until it takes it, [drain] between tries, at most [limitMs] by [nowMs];
     *  false when it gave up (1.4.0, #525: 1.3.x tried until release() interrupted it). Unit-tested with an encoder
     *  that never takes it. */
    fun queueEnd(tryQueue: () -> Boolean, drain: () -> Unit, nowMs: () -> Long, limitMs: Long = END_LIMIT_MS): Boolean {
        val t0 = nowMs()
        while (true) {
            if (tryQueue()) return true
            drain()
            if (nowMs() - t0 >= limitMs) return false
        }
    }

    /** The longest one item of the sound's work takes when the encoder lags: three refusals of 10 ms each and a buffer. */
    const val STOP_ITEM_MS = 50L

    /** The microphone's frames missing between the blocks encoded (1.3.3, #513): blocks the reader dropped leave a gap,
     *  which the encoder fills with silence so the sound after it stays on the take's timeline. Unit-tested. */
    class SoundGaps {
        private var next = -1L

        /** All the frames missing so far. */
        var missing = 0L
            private set

        /** A block of [frames] frames from frame [first]: the frames missing before it (none before the first). */
        fun before(first: Long, frames: Long): Long {
            val gap = if (next < 0) 0L else (first - next).coerceAtLeast(0L)
            next = maxOf(next, first + frames)
            missing += gap
            return gap
        }
    }

    /** Every block still queued when a take stops, oldest first, the queue then empty (1.3.2, #510). Unit-tested. */
    fun <T> drainForEnd(queue: java.util.concurrent.BlockingQueue<T>): List<T> = ArrayList<T>().also { queue.drainTo(it) }

    /** A 16-bit sample's full scale (#464): |-32768| is the largest. */
    const val FULL_SCALE = 32768.0

    /** How long the sound waits for the microphone's clock at most (#424). */
    const val HOLD_US = 150_000L

    /** After the muxer's end failed, whether the take is kept (#428): when it holds data, whatever
     *  the cause. */
    fun keepAfterStopFailure(bytes: Long, writeFailed: Boolean): Boolean = bytes > 0 || writeFailed

    /** The take stops when the file has reached [maxBytes] less a margin for the end (#393). */
    fun overLimit(bytes: Long, maxBytes: Long): Boolean = bytes >= maxBytes - minOf(maxBytes / 50, 8_000_000L)
}
