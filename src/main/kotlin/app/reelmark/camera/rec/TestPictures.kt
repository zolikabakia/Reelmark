package app.reelmark.camera.rec

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaFormat
import android.media.MediaMuxer
import android.util.Log
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Debug builds only (the `test_pictures` launch extra, 1.1.5, #446): pictures decoded at more than
 *  8 bits for the viewer's checks. Files pushed into the app's own `testpics` folder (a 16-bit PNG
 *  made on the computer) are published to Pictures/Reelmark, and a 10-bit AVIF is written with the
 *  phone's AV1 Main 10 encoder (a 10-bit HEIF needs an HEVC Main 10 encoder, which the emulator
 *  lacks). Never reached in a release build. */
object TestPictures {
    private const val TAG = "TestPictures"
    private const val TILE = 512
    /** MediaCodecInfo.CodecCapabilities.COLOR_FormatYUVP010 (Android 13): asked for only on 13+. */
    private const val COLOR_P010 = 0x36

    /** Publishes every file in testpics, then (if [avifWidth] > 0) a 4:3 10-bit AVIF that wide. */
    fun make(c: Context, avifWidth: Int) {
        val dir = File(c.getExternalFilesDir(null), "testpics")
        for (f in dir.listFiles()?.sortedBy { it.name } ?: emptyList()) {
            val format = when (f.extension.lowercase()) {
                "png" -> Formats.Still.PNG
                "avif" -> Formats.Still.AVIF
                "heic", "heif" -> Formats.Still.HEIC
                else -> null
            } ?: continue
            val uri = StillWriter.save(c, "RMTEST_" + f.nameWithoutExtension, format) { out -> f.inputStream().use { it.copyTo(out) } }
            Log.i(TAG, "published ${f.name} (${f.length() / 1000} KB): $uri")
        }
        if (avifWidth > 0 && android.os.Build.VERSION.SDK_INT < 33) Log.w(TAG, "a 10-bit AVIF needs Android 13+ (P010 input)")
        if (avifWidth > 0 && android.os.Build.VERSION.SDK_INT >= 33) {
            val w = avifWidth and 1.inv()
            val h = (avifWidth * 3 / 4) and 1.inv()
            val t0 = System.currentTimeMillis()
            val bytes = try {
                avif10(w, h)
            } catch (e: Exception) {
                Log.w(TAG, "10-bit AVIF failed: $e")
                null
            } ?: return
            val uri = StillWriter.save(c, "RMTEST_avif10_${w}x$h", Formats.Still.AVIF) { it.write(bytes) }
            Log.i(TAG, "10-bit AVIF ${w}x$h, ${bytes.size / 1000} KB in ${System.currentTimeMillis() - t0} ms: $uri")
        }
    }

    /** A smooth 10-bit gradient ([w] x [h]) as a grid of 512 x 512 AV1 Main 10 tiles in a HEIF file. */
    private fun avif10(w: Int, h: Int): ByteArray {
        val info = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { i ->
            i.isEncoder && i.supportedTypes.any { it.equals(Formats.MIME_AV1, true) } &&
                    i.getCapabilitiesForType(Formats.MIME_AV1).profileLevels.any { it.profile == MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10 }
        } ?: error("no AV1 Main 10 encoder")
        val cols = (w + TILE - 1) / TILE
        val rows = (h + TILE - 1) / TILE
        val tiles = cols * rows
        val codec = MediaCodec.createByCodecName(info.name)
        val tmp = File.createTempFile("rmtest", ".avif")
        try {
            codec.configure(MediaFormat.createVideoFormat(Formats.MIME_AV1, TILE, TILE).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, COLOR_P010)
                setInteger(MediaFormat.KEY_PROFILE, MediaCodecInfo.CodecProfileLevel.AV1ProfileMain10)
                setInteger(MediaFormat.KEY_FRAME_RATE, tiles)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
                setInteger(MediaFormat.KEY_BIT_RATE, (TILE * TILE * 2 * tiles).coerceAtMost(20_000_000))
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT709)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val bi = MediaCodec.BufferInfo()
            val samples = ArrayList<ByteArray>(tiles)
            var outFormat: MediaFormat? = null
            var fed = 0
            var done = false
            val t0 = System.currentTimeMillis()
            while (!done) {
                check(System.currentTimeMillis() - t0 < 600_000) { "the encoder took too long" }
                if (fed <= tiles) {
                    val i = codec.dequeueInputBuffer(2_000)
                    if (i >= 0) {
                        if (fed < tiles) {
                            val buf = codec.getInputBuffer(i) ?: error("no input buffer")
                            val n = fillP010(buf, w, h, (fed % cols) * TILE, (fed / cols) * TILE)
                            codec.queueInputBuffer(i, 0, n, fed * 1000L, 0)
                        } else codec.queueInputBuffer(i, 0, 0, fed * 1000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        fed++
                    }
                }
                val o = codec.dequeueOutputBuffer(bi, 2_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) outFormat = codec.outputFormat
                else if (o >= 0) {
                    val b = codec.getOutputBuffer(o)
                    if (b != null && bi.size > 0 && bi.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val a = ByteArray(bi.size)
                        b.position(bi.offset)
                        b.get(a)
                        samples += a
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (bi.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            val of = outFormat ?: error("no output format")
            check(samples.size == tiles) { "${samples.size} of $tiles tiles came out" }
            of.setString(MediaFormat.KEY_MIME, "image/avif")
            of.setInteger(MediaFormat.KEY_WIDTH, w)
            of.setInteger(MediaFormat.KEY_HEIGHT, h)
            of.setInteger(MediaFormat.KEY_TILE_WIDTH, TILE)
            of.setInteger(MediaFormat.KEY_TILE_HEIGHT, TILE)
            of.setInteger(MediaFormat.KEY_GRID_ROWS, rows)
            of.setInteger(MediaFormat.KEY_GRID_COLUMNS, cols)
            val mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
            try {
                val track = mux.addTrack(of)
                mux.start()
                samples.forEachIndexed { k, s ->
                    mux.writeSampleData(track, ByteBuffer.wrap(s), MediaCodec.BufferInfo().apply { set(0, s.size, k * 1000L, MediaCodec.BUFFER_FLAG_KEY_FRAME) })
                }
                mux.stop()
            } finally {
                mux.release()
            }
            return tmp.readBytes()
        } finally {
            codec.release()
            tmp.delete()
        }
    }

    /** One 512 x 512 tile at ([x0], [y0]) of the gradient in P010 (10 bits in the top of each
     *  little-endian 16-bit word; Y, then interleaved U V); returns the bytes written. */
    private fun fillP010(buf: ByteBuffer, w: Int, h: Int, x0: Int, y0: Int): Int {
        buf.clear()
        buf.order(ByteOrder.LITTLE_ENDIAN)
        for (y in 0 until TILE) for (x in 0 until TILE) {
            val gx = minOf(w - 1, x0 + x)
            val luma = 64 + (876L * gx / maxOf(1, w - 1)).toInt()   // 64..940, the limited range
            buf.putShort((luma shl 6).toShort())
        }
        for (y in 0 until TILE / 2) for (x in 0 until TILE / 2) {
            val gy = minOf(h - 1, y0 + 2 * y)
            val u = 512 + ((gy * 400L / maxOf(1, h - 1)).toInt() - 200)
            val v = 512 - ((gy * 400L / maxOf(1, h - 1)).toInt() - 200)
            buf.putShort((u shl 6).toShort())
            buf.putShort((v shl 6).toShort())
        }
        return buf.position()
    }
}
