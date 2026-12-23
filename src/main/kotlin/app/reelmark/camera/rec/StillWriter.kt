package app.reelmark.camera.rec

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import java.io.ByteArrayOutputStream
import java.io.OutputStream

/** Writes stills (frame grabs from the recording pipeline, or a DNG from the engine) into
 *  Pictures/Reelmark. JPEG, PNG and WebP come from Android's bitmap encoder; HEIC and AVIF from
 *  the phone's HEVC / AV1 encoder in Android's HEIF muxer; JPEG XL from the bundled libjxl
 *  ([JxlNative]). Runs on a background thread. */
object StillWriter {
    private const val TAG = "StillWriter"
    const val FOLDER = "Reelmark"

    /** Encodes [bmp] as [format]; null (and logged) if this phone can't. */
    fun encode(bmp: Bitmap, format: Formats.Still, quality: Int = 95, recording: Boolean = false): ByteArray? = try {
        when (format) {
            Formats.Still.JPEG -> compress(bmp, Bitmap.CompressFormat.JPEG, quality)
            Formats.Still.PNG -> compress(bmp, Bitmap.CompressFormat.PNG, 100)
            Formats.Still.WEBP -> compress(bmp, Bitmap.CompressFormat.WEBP_LOSSY, quality)
            Formats.Still.HEIC -> heif(bmp, Formats.MIME_HEVC, Formats.MIME_HEIC, quality)
            Formats.Still.AVIF -> heif(bmp, Formats.MIME_AV1, "image/avif", quality)
            Formats.Still.JXL -> JxlNative.encode(bmp, quality, if (recording) JxlNative.BUDGET_RECORDING else JxlNative.BUDGET)
            Formats.Still.DNG -> null   // from the engine's RAW capture, not a frame grab
        }
    } catch (e: Throwable) {   // OutOfMemoryError too: a still never stops the app or a take (#176)
        Log.e(TAG, "${format.title} encoding failed", e)
        null
    }

    private fun compress(bmp: Bitmap, f: Bitmap.CompressFormat, q: Int): ByteArray =
            ByteArrayOutputStream().also { bmp.compress(f, q, it) }.toByteArray()

    /** One still through a video encoder into a HEIF file (HEIC, or AVIF on Android 14+). Larger
     *  than the encoder takes (Android's software encoders stop at 512 x 512), it is a grid of
     *  512 x 512 tiles, one coded frame each, which HEIF puts back together. */
    private fun heif(src: Bitmap, codecMime: String, imageMime: String, quality: Int): ByteArray? {
        val w = src.width and 1.inv()
        val h = src.height and 1.inv()
        val codec = MediaCodec.createEncoderByType(codecMime)
        val caps = codec.codecInfo.getCapabilitiesForType(codecMime).videoCapabilities
        val whole = caps.isSizeSupported(w, h)
        val tw = if (whole) w else TILE
        val th = if (whole) h else TILE
        val cols = (w + tw - 1) / tw
        val rows = (h + th - 1) / th
        val tmp = java.io.File.createTempFile("rmstill", ".heif")
        try {
            val fmt = MediaFormat.createVideoFormat(codecMime, tw, th).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)
                setInteger(MediaFormat.KEY_FRAME_RATE, 1)
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 0)
                // plenty of bits for one frame: ~quality/20 bits a pixel (95 -> ~4.75)
                setInteger(MediaFormat.KEY_BIT_RATE, (tw.toLong() * th * quality / 20).coerceIn(500_000, 100_000_000).toInt())
                setInteger(MediaFormat.KEY_COLOR_STANDARD, MediaFormat.COLOR_STANDARD_BT601_PAL)
                setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
                setInteger(MediaFormat.KEY_COLOR_TRANSFER, MediaFormat.COLOR_TRANSFER_SDR_VIDEO)
            }
            codec.configure(fmt, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val pixels = IntArray(w * h)
            src.getPixels(pixels, 0, w, 0, 0, w, h)
            val info = MediaCodec.BufferInfo()
            var outFormat: MediaFormat? = null
            val tiles = cols * rows
            val samples = ArrayList<ByteArray>(tiles)
            var fed = 0
            var done = false
            val t0 = System.currentTimeMillis()
            while (!done) {
                check(System.currentTimeMillis() - t0 < 20_000) { "the encoder took too long" }
                if (fed <= tiles) {
                    val i = codec.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        if (fed < tiles) {
                            val img = codec.getInputImage(i) ?: error("no input image")
                            fillYuv(img, pixels, w, h, (fed % cols) * tw, (fed / cols) * th, tw, th)
                            codec.queueInputBuffer(i, 0, tw * th * 3 / 2, fed * 1000L, 0)
                        } else {
                            codec.queueInputBuffer(i, 0, 0, fed * 1000L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        }
                        fed++
                    }
                }
                val o = codec.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) outFormat = codec.outputFormat
                else if (o >= 0) {
                    val buf = codec.getOutputBuffer(o)
                    if (buf != null && info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        val b = ByteArray(info.size)
                        buf.position(info.offset)
                        buf.get(b)
                        samples += b   // one coded tile
                    }
                    codec.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) done = true
                }
            }
            val of = outFormat ?: error("no output format")
            check(samples.size == tiles) { "${samples.size} of $tiles tiles came out" }
            of.setString(MediaFormat.KEY_MIME, imageMime)
            of.setInteger(MediaFormat.KEY_WIDTH, w)
            of.setInteger(MediaFormat.KEY_HEIGHT, h)
            if (!whole) {
                of.setInteger(MediaFormat.KEY_TILE_WIDTH, tw)
                of.setInteger(MediaFormat.KEY_TILE_HEIGHT, th)
                of.setInteger(MediaFormat.KEY_GRID_ROWS, rows)
                of.setInteger(MediaFormat.KEY_GRID_COLUMNS, cols)
            }
            val mux = MediaMuxer(tmp.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_HEIF)
            try {
                val track = mux.addTrack(of)
                mux.start()
                samples.forEachIndexed { i, s ->
                    val data = java.nio.ByteBuffer.wrap(s)
                    val bi = MediaCodec.BufferInfo().apply { set(0, s.size, i * 1000L, MediaCodec.BUFFER_FLAG_KEY_FRAME) }
                    mux.writeSampleData(track, data, bi)
                }
                mux.stop()
            } finally {
                mux.release()
            }
            return tmp.readBytes()
        } finally {
            try {
                codec.stop()
            } catch (_: IllegalStateException) {
                // never started
            }
            codec.release()
            tmp.delete()
        }
    }

    private const val TILE = 512

    /** The [tw] x [th] region at ([x0], [y0]) of the [w] x [h] ARGB picture into the encoder's
     *  YUV 4:2:0 image (BT.601, limited range), any plane layout; past the picture's edge the edge
     *  pixels repeat. */
    private fun fillYuv(img: android.media.Image, argb: IntArray, w: Int, h: Int, x0: Int, y0: Int, tw: Int, th: Int) {
        val y = img.planes[0]
        val u = img.planes[1]
        val v = img.planes[2]
        val yb = y.buffer
        val ub = u.buffer
        val vb = v.buffer
        for (row in 0 until th) for (col in 0 until tw) {
            val p = argb[minOf(y0 + row, h - 1) * w + minOf(x0 + col, w - 1)]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            yb.put(row * y.rowStride + col * y.pixelStride, (((66 * r + 129 * g + 25 * b + 128) shr 8) + 16).toByte())
            if (row % 2 == 0 && col % 2 == 0) {
                val ui = (row / 2) * u.rowStride + (col / 2) * u.pixelStride
                val vi = (row / 2) * v.rowStride + (col / 2) * v.pixelStride
                ub.put(ui, (((-38 * r - 74 * g + 112 * b + 128) shr 8) + 128).toByte())
                vb.put(vi, (((112 * r - 94 * g - 18 * b + 128) shr 8) + 128).toByte())
            }
        }
    }

    /** A new pending entry in Pictures/Reelmark; [write] fills it; published when it succeeds,
     *  removed when it doesn't. Returns the entry or null. */
    fun save(c: Context, name: String, format: Formats.Still, write: (OutputStream) -> Unit): Uri? {
        val cr = c.contentResolver
        val cv = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "$name.${format.ext}")
            put(MediaStore.Images.Media.MIME_TYPE, format.mime)
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/" + FOLDER)
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = cr.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv) ?: return null
        return try {
            (cr.openOutputStream(uri) ?: error("can't open the still")).use(write)
            cr.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            uri
        } catch (e: Throwable) {   // also OutOfMemoryError (#176): the pending entry is removed
            Log.e(TAG, "still not saved", e)
            try {
                cr.delete(uri, null, null)
            } catch (_: Exception) {
                // nothing to remove
            }
            null
        }
    }
}

/** Reelmark's JPEG XL encoder: libjxl (BSD-3-Clause) built for Android and called through JNI
 *  (src/main/cpp). [loaded] is false where the library can't load; the format is greyed out. */
object JxlNative {
    val loaded: Boolean = try {
        System.loadLibrary("rmjxl")
        true
    } catch (e: Throwable) {
        Log.w("JxlNative", "libjxl not loaded", e)
        false
    }

    /** RGBA pixels to a JPEG XL file; [distance] is libjxl's Butteraugli distance (1 = visually
     *  lossless), [effort] 1..9. Null on failure. */
    @JvmStatic
    private external fun encodeRgba(rgba: ByteArray, width: Int, height: Int, distance: Float, effort: Int, budgetBytes: Long): ByteArray?

    /** libjxl's memory budget for one still (#192): past it the encode fails with an error
     *  rather than the app running out of memory; smaller while a take is recording. */
    const val BUDGET = 512L * 1024 * 1024
    const val BUDGET_RECORDING = 192L * 1024 * 1024

    @JvmStatic
    private external fun decodeRgba(jxl: ByteArray, size: IntArray): ByteArray?

    /** A .jxl back to a bitmap (the self-test checks a still holds its picture). */
    fun decode(jxl: ByteArray): Bitmap? {
        if (!loaded) return null
        val size = IntArray(2)
        val px = decodeRgba(jxl, size) ?: return null
        return Bitmap.createBitmap(size[0], size[1], Bitmap.Config.ARGB_8888).apply {
            copyPixelsFromBuffer(java.nio.ByteBuffer.wrap(px))
        }
    }

    fun encode(bmp: Bitmap, quality: Int, budgetBytes: Long = BUDGET): ByteArray? {
        if (!loaded) return null
        val buf = java.nio.ByteBuffer.allocate(bmp.width * bmp.height * 4)
        bmp.copyPixelsToBuffer(buf)   // ARGB_8888 is stored as RGBA bytes
        // quality 95 -> distance ~0.6; 75 -> 2.5 (libjxl's own mapping, roughly)
        val distance = (0.1f + (100 - quality) * 0.09f).coerceIn(0.1f, 15f)
        return encodeRgba(buf.array(), bmp.width, bmp.height, distance, 3, budgetBytes)
    }
}
