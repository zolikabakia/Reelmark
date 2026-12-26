package app.reelmark.camera

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.os.Handler
import android.os.Looper
import android.util.Log
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.sqrt

/** Listens to the microphone while not recording, so the level meters move before you press
 *  record. Stopped the moment recording starts (the recorder needs the microphone).
 *  VU ballistics average over ~300 ms; PPM shows the peak of each ~10 ms block.
 *
 *  Each start is its own run with its own stop flag. The run's thread opens, reads and always
 *  releases its microphone itself; stop() only clears the flag and makes a blocked read return,
 *  so it never waits on the caller's thread (the record press) and never releases a microphone
 *  another thread is still using (#44, #59, #84). [factory] and [ui] are replaced in tests (a
 *  fake microphone; no UI handler: levels go straight to [out]).
 */
internal class AudioMeter(
        private val out: Levels,
        private val factory: MicFactory = MicFactory(::openAudioRecord),
        private val ui: Handler? = Handler(Looper.getMainLooper()),
) {
    fun interface Levels {
        fun onLevels(leftDb: Float, rightDb: Float)
    }

    /** Where samples come from (an AudioRecord; a fake in tests). */
    fun interface Reader {
        fun read(buf: ShortArray, off: Int, len: Int): Int

        /** What is already waiting, without waiting for more (READ_NON_BLOCKING); 0 for none. */
        fun readNow(buf: ShortArray, off: Int, len: Int): Int = 0

        /** When the newest sample read was captured, on the microphone's own clock (System.nanoTime's base);
         *  -1 when it can't say (1.3.0, #499: the meter's chain from the sound to the screen). */
        fun newestCaptureNs(): Long = -1L
    }

    /** A microphone: an AudioRecord, or a fake in tests. */
    interface Mic : Reader {
        fun start()

        /** The input it reads (a MediaRecorder.AudioSource; -1 unknown, a test's fake). */
        val source: Int get() = -1

        /** Makes a blocked read() return; may be called from any thread. */
        fun stop()

        fun release()
    }

    /** Opens a microphone (on the run's thread); null if it can't. */
    fun interface MicFactory {
        fun open(channels: Int, source: Int, device: AudioDeviceInfo?): Mic?
    }

    /** One listening session. */
    class Run {
        @Volatile var running = true
        @Volatile var mic: Mic? = null
        var thread: Thread? = null
    }

    private var run: Run? = null

    @get:Synchronized
    val isRunning: Boolean get() = run != null

    /** Start listening: [source] is a MediaRecorder.AudioSource, [mic] a preferred built-in
     *  microphone or null. Returns at once; the microphone is opened on the meter's thread. */
    @Synchronized
    fun start(channels: Int, vu: Boolean, source: Int, mic: AudioDeviceInfo?): Run {
        run?.let { return it }
        val r = Run()
        run = r
        r.thread = Thread({ listen(r, channels, vu, source, mic) }, "audiometer").apply { start() }
        return r
    }

    private fun listen(r: Run, channels: Int, vu: Boolean, source: Int, device: AudioDeviceInfo?) {
        try {
            listenOnce(r, channels, vu, source, device)
        } finally {
            ended(r)
        }
    }

    /** A run that ends by itself (the microphone couldn't open, or died) is over: it no longer
     *  counts as running, so the next start makes a new one, and the meters fall to silence
     *  instead of freezing at the last level (#120). */
    private fun ended(r: Run) {
        val mine = synchronized(this) {
            (run === r).also { if (it) run = null }
        }
        if (mine)
            post { out.onLevels(-90f, -90f) }
    }

    private fun listenOnce(r: Run, channels: Int, vu: Boolean, source: Int, device: AudioDeviceInfo?) {
        val m = try {
            factory.open(channels, source, device)
        } catch (e: Exception) {
            warn("mic unavailable", e)
            null
        } ?: return
        try {
            r.mic = m            // published before the check: a stop() from now on reaches it
            if (!r.running)      // stopped while opening
                return
            m.start()
            // the meter's source heard as the recording's (1.4.4, #565): its offset from the recording's source, measured
            // side by side by the source check and kept per pair
            val off = if (m.source >= 0 && m.source != source) sourceOffsetDb(m.source, source) else 0f
            if (off != 0f) note(String.format(java.util.Locale.US, "meter reader (#565): source %d read %+.1f dB to match the recording's %d", m.source, off, source))
            loop(m, channels, vu, r) { l, rr -> post { out.onLevels(MeterChain.calibrated(l, off), MeterChain.calibrated(rr, off)) } }
        } catch (e: Exception) {
            warn("meter stopped", e)
        } finally {
            r.mic = null
            try {
                m.release()      // always here, on this thread
            } catch (_: Exception) {
                // already gone
            }
        }
    }

    private fun post(x: () -> Unit) {
        if (ui != null) ui.post(x) else x()
    }

    /** When the newest sample the meter read was captured (ns, -1 unknown; 1.3.0, #499). */
    fun newestCaptureNs(): Long = run?.mic?.newestCaptureNs() ?: -1L

    /** Stops the run and waits up to [timeoutMs] for its thread to have released the microphone (1.4.9, #599: the source
     *  check opened two more readers while the meter's was still open). Off the screen's thread only. Whether it ended. */
    fun stopAndJoin(timeoutMs: Long): Boolean {
        val t = synchronized(this) { run?.thread }
        stop()
        if (t != null && t !== Thread.currentThread()) try {
            t.join(timeoutMs)
        } catch (_: InterruptedException) {
            return false
        }
        return t?.isAlive != true
    }

    /** Stops the run without waiting: the run's thread releases the microphone. */
    @Synchronized
    fun stop() {
        val r = run ?: return
        run = null
        r.running = false
        r.mic?.stop()   // makes a blocked read() return
        post { out.onLevels(-90f, -90f) }
    }

    /** The meter's ballistics (1.1.2, #417), one rule for the idle meter and a take's: VU averages
     *  the level (rms x 1.414, so a sine reads its peak) with a ~300 ms rise, PPM shows each reading's
     *  peak. [next] takes a reading of [dtMs] (10 ms blocks when idle, the recorder's ~40 ms polls in
     *  a take), so the same sound moves the needle at the same speed either way. Pure; unit-tested. */
    class Ballistics(val vu: Boolean) {
        private var avg = 0.0

        /** A reading's peak and rms (0..1, full scale = 1) lasting [dtMs]: the level in dBFS. */
        fun next(peak: Double, rms: Double, dtMs: Double): Float {
            val lvl = if (vu) {
                // 0.099 of the way per 10 ms block, as before, for any reading's length
                val k = 1 - Math.pow(1 - VU_STEP, dtMs.coerceAtLeast(0.0) / 10.0)
                avg += (rms * 1.414 - avg) * k
                avg
            } else peak
            return if (lvl <= 1e-5) -90f else (20 * log10(lvl)).toFloat()
        }

        companion object {
            const val VU_STEP = 0.033 * 3   // ~300 ms integration in 10 ms blocks
        }
    }

    companion object {
        /** The meter source's offset (dB) from the recording's (meter source, recording source; 1.4.4, #565). Set by the
         *  camera screen from what the source check kept; 0 until measured. */
        @Volatile var sourceOffsetDb: (Int, Int) -> Float = { _, _ -> 0f }

        /** Reads the meter's source and the recording's [recSource] side by side for [ms] (1.4.4, #565) and returns the
         *  meter source, its rms level and the recording source's (dBFS), or null when the two couldn't be opened
         *  together. Blocks: run it off the screen's thread, with the meter stopped. */
        @SuppressLint("MissingPermission")
        fun compareSources(recSource: Int, ms: Long, device: AudioDeviceInfo?): FloatArray? {
            val external = device != null && device.type != AudioDeviceInfo.TYPE_BUILTIN_MIC
            val cfg = AudioFormat.CHANNEL_IN_MONO
            val min = AudioRecord.getMinBufferSize(RATE, cfg, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0) return null
            // the meter's own source, picked as the meter picks it (1.4.9, #598: the same list, the same opener and buffer)
            var opened: AudioRecord? = null
            val ms0 = MeterChain.pickSource(MeterChain.meterSources(recSource, android.os.Build.VERSION.SDK_INT, external)) { s ->
                openRecord(s, cfg, MeterChain.meterBufferBytes(min), device)?.also { opened = it } != null
            } ?: return null
            val ar = opened ?: return null
            if (ms0 == recSource) {   // the meter reads the recording's own source: nothing to compare
                ar.release()
                return floatArrayOf(ms0.toFloat(), 0f, 0f)
            }
            val b = openRecord(recSource, cfg, MeterChain.meterBufferBytes(min), device) ?: run { ar.release(); return null }
            val a = ar
            return try {
                a.startRecording()
                b.startRecording()
                val bufA = ShortArray(RATE / 100)
                val bufB = ShortArray(RATE / 100)
                var sa = 0.0
                var sb = 0.0
                var na = 0L
                var nb = 0L
                val end = android.os.SystemClock.uptimeMillis() + ms
                while (android.os.SystemClock.uptimeMillis() < end) {
                    val ga = a.read(bufA, 0, bufA.size)
                    for (i in 0 until maxOf(0, ga)) { val v = bufA[i] / 32768.0; sa += v * v }
                    na += maxOf(0, ga)
                    val gb = b.read(bufB, 0, bufB.size)
                    for (i in 0 until maxOf(0, gb)) { val v = bufB[i] / 32768.0; sb += v * v }
                    nb += maxOf(0, gb)
                }
                fun db(s: Double, n: Long): Float { val r = rmsOf(s, n); return if (r <= 1e-5) -90f else (20 * log10(r)).toFloat() }
                floatArrayOf(ms0.toFloat(), db(sa, na), db(sb, nb))
            } catch (e: Exception) {
                warn("source check failed", e)
                null
            } finally {
                try { a.stop(); b.stop() } catch (_: Exception) { }
                a.release()
                b.release()
            }
        }

        /** The rms of [n] samples whose squares (0..1 full scale) add up to [sumSq] (#431). */
        fun rmsOf(sumSq: Double, n: Long): Double = if (n <= 0) 0.0 else Math.sqrt(sumSq / n)

        /** A take's meter averages (VU) only where the recorder measures the rms (1.1.8, #463): a WebM
         *  take; an MP4 take's MediaRecorder gives only a peak, so its meter shows Peak. Pure. */
        fun takeVu(vuChosen: Boolean, webm: Boolean): Boolean = vuChosen && webm

        /** One take-meter reading (1.1.8, #472): [levels] = peak, rms (-1: none) and, from a WebM
         *  take, how many ms of sound they cover; [pollMs] the poll's real length. A WebM poll with no
         *  new sound (0 ms) is skipped (it read as silence: VU pumped low, Peak dipped); the
         *  ballistics get the sound's own length where it is known. Null: nothing to show. Pure;
         *  unit-tested. */
        fun takeReading(bal: Ballistics, levels: DoubleArray, pollMs: Double): Float? {
            // the take's sound has stopped (1.2.2, #477): silence for the poll's length, so the meter
            // falls to the floor rather than freezing on its last level
            if (levels.size > 3 && levels[3] <= 0.0) return bal.next(0.0, 0.0, pollMs)
            val ms = if (levels.size > 2) levels[2] else pollMs
            if (levels.size > 2 && ms <= 0.0) return null
            return bal.next(levels[0], takeRms(levels[0], levels[1]), ms)
        }

        /** The rms a take's meter averages (#431): the recorder's own when it measures one (a WebM
         *  take: [rms] >= 0), else the peak's sine equivalent (MediaRecorder gives only a peak).
         *  Pure; unit-tested. */
        fun takeRms(peak: Double, rms: Double): Double = if (rms >= 0) rms else peak / 1.414

        private const val RATE = 48000
        /** A wait longer than this is a backlog: measured from its newest data only (#410, #438). */
        const val BACKLOG_MS = 50

        private fun note(what: String) {
            try {
                Log.i("AudioMeter", what)
            } catch (_: RuntimeException) {
                // no Android log (unit tests on the computer)
            }
        }

        private fun warn(what: String, e: Exception) {
            try {
                Log.w("AudioMeter", what, e)
            } catch (_: RuntimeException) {
                // no Android log (unit tests on the computer)
            }
        }

        /** An AudioRecord of [source] with [buffer] bytes, routed to [device] (the chosen microphone; null: the system's),
         *  or null when it won't open (released then). The one open-and-route step for the meter's reader and both of the
         *  source check's readers (1.4.10, #603: the check's readers weren't routed, so with microphone 2 chosen its offset
         *  belonged to another microphone). */
        @SuppressLint("MissingPermission")
        private fun openRecord(source: Int, cfg: Int, buffer: Int, device: AudioDeviceInfo?): AudioRecord? = try {
            val r = AudioRecord(source, RATE, cfg, AudioFormat.ENCODING_PCM_16BIT, buffer)
            if (r.state == AudioRecord.STATE_INITIALIZED) r.also { if (device != null) it.setPreferredDevice(device) } else { r.release(); null }
        } catch (_: Exception) {
            null
        }

        @SuppressLint("MissingPermission")
        private fun openAudioRecord(channels: Int, source: Int, device: AudioDeviceInfo?): Mic? {
            val cfg = if (channels == 1) AudioFormat.CHANNEL_IN_MONO else AudioFormat.CHANNEL_IN_STEREO
            val min = AudioRecord.getMinBufferSize(RATE, cfg, AudioFormat.ENCODING_PCM_16BIT)
            if (min <= 0)
                return null
            // 1.4.3 (#551): the meter's own reader through a low-latency source, with the smallest buffer the phone
            // allows (MeterChain.meterSources, meterBufferBytes). On the test phone the recording's source (the tuned
            // camera microphone) handed its sound over ~165 ms after it was captured, which was most of the meter's
            // ~190 ms chain; the recording itself keeps the source chosen
            // (1.4.9, #597: the recording's own source where it decides the route, a chosen external device too; #598: picked
            // by the same rule as the source check)
            val external = device != null && device.type != AudioDeviceInfo.TYPE_BUILTIN_MIC
            var found: AudioRecord? = null
            val s = MeterChain.pickSource(MeterChain.meterSources(source, android.os.Build.VERSION.SDK_INT, external)) { cand ->
                openRecord(cand, cfg, MeterChain.meterBufferBytes(min), device)?.also { found = it } != null
            }
            val rec = found ?: return null   // routed to the chosen microphone by openRecord (#603)
            note("meter reader (#551): source $s (the recording's $source), buffer $min bytes")
            val chosen = s ?: rec.audioSource
            return object : Mic {
                override val source: Int = chosen
                @Volatile private var framesRead = 0L
                private val ts = android.media.AudioTimestamp()
                override fun start() = rec.startRecording()
                override fun read(buf: ShortArray, off: Int, len: Int) = rec.read(buf, off, len).also { if (it > 0) framesRead += it / channels }
                override fun readNow(buf: ShortArray, off: Int, len: Int) =
                        rec.read(buf, off, len, AudioRecord.READ_NON_BLOCKING).also { if (it > 0) framesRead += it / channels }
                override fun newestCaptureNs(): Long = try {
                    if (rec.getTimestamp(ts, android.media.AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS)
                        ts.nanoTime + (framesRead - ts.framePosition) * 1_000_000_000L / RATE
                    else -1L
                } catch (_: Exception) {
                    -1L
                }
                override fun stop() {
                    try {
                        rec.stop()
                    } catch (_: Exception) {
                        // not started yet, or already released
                    }
                }
                override fun release() = rec.release()
            }
        }

        /** Read and measure until the run is stopped or the reader fails. Returns the number of
         *  blocks read. Internal so unit tests can drive it with a fake reader.
         *
         *  After each block it takes whatever else is already waiting and measures only the newest
         *  full block (1.1.2, #410: a stall when a take starts left a backlog the meter, reading one
         *  block at a time at the sound's own pace, never caught up on, so it lagged for the whole
         *  take). */
        fun loop(reader: Reader, ch: Int, vu: Boolean, r: Run, sink: Levels): Int {
            val buf = ShortArray(RATE / 100 * ch)   // 10 ms blocks
            val spare = ShortArray(buf.size)
            val bal = arrayOf(Ballistics(vu), Ballistics(vu))   // the same rule a take's meter uses (#417)
            val peak = DoubleArray(2)
            val sq = DoubleArray(2)
            val db = FloatArray(2)
            // the loudest sample since the last report (1.1.6, #452): Peak shows every block's peak,
            // not only the reporting block's (2 of 3 10 ms blocks' transients were never shown)
            val held = DoubleArray(2)
            var n = 0
            var skippedTotal = 0L
            var sinceReportMs = 0.0
            val backlog = BACKLOG_MS * RATE / 1000 * ch   // samples
            fun add(b: ShortArray, len: Int) {
                for (i in 0 until len) {
                    val c = if (ch == 1) 0 else i % 2
                    val v = abs(b[i].toInt()) / 32768.0
                    if (v > peak[c]) peak[c] = v
                    sq[c] += v * v
                }
            }
            while (r.running) {
                val got = reader.read(buf, 0, buf.size)
                if (got < 0)
                    break   // dead recorder (e.g. the audio server restarted): end this run
                if (got == 0)
                    continue
                peak.fill(0.0)
                sq.fill(0.0)
                add(buf, got)
                var total = got
                // what else is already waiting is measured too (1.1.4, #438: a phone that delivers
                // 20 ms at a time left every other block unmeasured, the needle rose at half speed);
                // a backlog longer than BACKLOG_MS (after a stall) counts from its newest data only (#410)
                var skipped = 0
                while (true) {
                    val more = reader.readNow(spare, 0, spare.size)
                    if (more <= 0) break
                    if (total + more > backlog) {
                        held.fill(0.0)   // older than the backlog (#452)
                        peak.fill(0.0)
                        sq.fill(0.0)
                        total = 0
                        skipped++
                    }
                    add(spare, more)
                    total += more
                    if (more < spare.size) break   // a part block: the sound now
                }
                if (skipped > 0) {
                    skippedTotal += skipped
                    if (skippedTotal == skipped.toLong() || skipped >= 5) note("meter caught up: ${skipped * 10} ms of backlog skipped (#410)")
                }
                if (ch == 1) {
                    peak[1] = peak[0]
                    sq[1] = sq[0]
                }
                // the length really read, as the ballistics' time (#438)
                val ms = total * 1000.0 / (RATE * ch)
                for (c in 0..1) {
                    held[c] = maxOf(held[c], peak[c])
                    db[c] = bal[c].next(held[c], sqrt(sq[c] / maxOf(1, total / ch)), ms)
                }
                n++
                sinceReportMs += ms
                if (sinceReportMs >= 29.5 || skipped > 0) {   // ~33 updates a second; at once after a backlog
                    sink.onLevels(db[0], db[1])
                    sinceReportMs = 0.0
                    held.fill(0.0)
                }
            }
            return n
        }
    }
}
