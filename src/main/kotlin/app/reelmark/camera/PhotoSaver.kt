package app.reelmark.camera

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.params.ColorSpaceTransform
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.util.Log
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.StillWriter
import net.sourceforge.opencamera.cameracontroller.RawImage
import java.io.ByteArrayInputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves the photo mode's pictures (#273): the camera's full-size JPEG as it is, or cropped to
 *  the chosen shape and written in the chosen format; the RAW frame as a DNG written by
 *  Reelmark's own DngWriter; brackets fused into one HDR picture. Runs on the photo thread. */
internal object PhotoSaver {
    private const val TAG = "Reelmark"

    /** The DNG's description from the camera: its black and white levels (this frame's own
     *  where the camera reports them), colour matrices, neutral point and the orientation the
     *  engine worked out; cropped to [aspect] through DNG's default crop (the RAW pixels all stay). */
    /** A RAW frame in the app's own memory (#354): the camera's Image is closed as soon as it
     *  arrives, so a camera closing (Home, a reopen) never takes a frame still to be written with
     *  it. A frame that isn't 16-bit RAW keeps the engine's image (Android's own writer needs it). */
    class RawFrame private constructor(val characteristics: CameraCharacteristics, val captureResult: android.hardware.camera2.CaptureResult,
                                       val width: Int, val height: Int, val exifOrientation: Int,
                                       val data: java.nio.ByteBuffer?, private var original: RawImage?) {
        /** Writes a frame that isn't 16-bit RAW with Android's writer. */
        fun writeOriginal(out: java.io.OutputStream) = original?.writeImage(out)

        fun release() {
            original?.close()
            original = null
        }

        companion object {
            /** Copies [raw]'s rows out and closes it (16-bit RAW), on the thread that received it. */
            fun of(raw: RawImage): RawFrame {
                val img = raw.image
                if (img.format != ImageFormat.RAW_SENSOR)
                    return RawFrame(raw.characteristics, raw.captureResult, img.width, img.height, raw.exifOrientation, null, raw)
                val plane = img.planes[0]
                val data = RawRules.copyRows(plane.buffer, plane.rowStride, img.width * 2, img.height)
                val f = RawFrame(raw.characteristics, raw.captureResult, img.width, img.height, raw.exifOrientation, data, null)
                raw.close()
                return f
            }
        }
    }

    fun dngMeta(raw: RawFrame, aspect: PhotoRules.Aspect?): DngWriter.Meta {
        val ch = raw.characteristics
        val res = raw.captureResult
        val w = raw.width
        val h = raw.height
        val pattern = ch.get(CameraCharacteristics.SENSOR_BLACK_LEVEL_PATTERN)
        val black = res.get(CaptureResult.SENSOR_DYNAMIC_BLACK_LEVEL)?.takeIf { it.size == 4 }
                ?: FloatArray(4) { i -> pattern?.getOffsetForIndex(i % 2, i / 2)?.toFloat() ?: 0f }
        val white = res.get(CaptureResult.SENSOR_DYNAMIC_WHITE_LEVEL)?.takeIf { it > 0 }
                ?: ch.get(CameraCharacteristics.SENSOR_INFO_WHITE_LEVEL) ?: 1023
        fun mat(t: ColorSpaceTransform?) = t?.let { m -> DoubleArray(9) { i -> m.getElement(i % 3, i / 3).toDouble() } }
        // green = 1, as DNG readers expect (the emulator reports 1023/1023/1023)
        val neutral = res.get(CaptureResult.SENSOR_NEUTRAL_COLOR_POINT)?.takeIf { it.size == 3 }?.let { r -> DoubleArray(3) { r[it].toDouble() } }
                ?.let { n -> DngWriter.normalNeutral(n) }
        // the sensor's active area, where the RAW frame is the whole pixel array
        val pa = ch.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val act = ch.get(CameraCharacteristics.SENSOR_INFO_PRE_CORRECTION_ACTIVE_ARRAY_SIZE)
        val active = if (pa != null && act != null && pa.width == w && pa.height == h && (act.width() != w || act.height() != h))
            intArrayOf(act.top, act.left, act.bottom, act.right) else null
        val aw = active?.let { it[3] - it[1] } ?: w
        val ah = active?.let { it[2] - it[0] } ?: h
        val crop = if (aspect != null && PhotoRules.needsCrop(aw, ah, aspect)) PhotoRules.crop(aw, ah, aspect).let {
            intArrayOf(it[0] and 1.inv(), it[1] and 1.inv(), it[2], it[3]) } else null
        val two = mat(ch.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM2))
        // the lens shading map the camera measured for this frame (#337: without it phone DNGs
        // opened with dark, tinted corners)
        val shading = try {
            res.get(CaptureResult.STATISTICS_LENS_SHADING_CORRECTION_MAP)?.let { map ->
                val g = FloatArray(map.gainFactorCount)
                map.copyGainFactors(g, 0)
                DngWriter.Shading(map.columnCount, map.rowCount, g)
            }
        } catch (_: RuntimeException) {
            null
        }
        return DngWriter.Meta(
                shading = shading,
                width = w, height = h,
                cfa = ch.get(CameraCharacteristics.SENSOR_INFO_COLOR_FILTER_ARRANGEMENT) ?: 0,
                black = black, white = white,
                colorMatrix1 = mat(ch.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1)),
                colorMatrix2 = two,
                forwardMatrix1 = mat(ch.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX1)),
                forwardMatrix2 = mat(ch.get(CameraCharacteristics.SENSOR_FORWARD_MATRIX2)),
                calibration1 = mat(ch.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM1)),
                calibration2 = mat(ch.get(CameraCharacteristics.SENSOR_CALIBRATION_TRANSFORM2)),
                illuminant1 = ch.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT1) ?: 21,
                illuminant2 = ch.get(CameraCharacteristics.SENSOR_REFERENCE_ILLUMINANT2)?.toInt() ?: 0,
                asShotNeutral = neutral,
                orientation = raw.exifOrientation.takeIf { it in 1..8 } ?: 1,
                make = Build.MANUFACTURER.ifEmpty { "Android" },
                model = Build.MODEL.ifEmpty { "Camera" },
                dateTime = SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).format(Date()),
                exposureNs = res.get(CaptureResult.SENSOR_EXPOSURE_TIME) ?: 0L,
                iso = res.get(CaptureResult.SENSOR_SENSITIVITY) ?: 0,
                fNumber = res.get(CaptureResult.LENS_APERTURE) ?: 0f,
                focalMm = res.get(CaptureResult.LENS_FOCAL_LENGTH) ?: 0f,
                crop = crop, activeArea = active)
    }

    /** Writes [raw] as a DNG named [name]; closes it. Null when it couldn't be saved. */
    fun saveDng(c: Context, raw: RawFrame, name: String, aspect: PhotoRules.Aspect?): Uri? = try {
        val t0 = SystemClock.uptimeMillis()
        val buf = raw.data
        val uri = if (buf == null) {
            // not 16-bit RAW: Android's own writer, the only one that knows the packing
            StillWriter.save(c, name, Formats.Still.DNG) { raw.writeOriginal(it) }
        } else {
            val m = dngMeta(raw, aspect)
            val stride = raw.width * 2   // the copy's rows lie end to end (#354)
            StillWriter.save(c, name, Formats.Still.DNG) { out ->
                val bo = java.io.BufferedOutputStream(out, 1 shl 20)
                DngWriter.write(bo, m) { y, dst ->
                    buf.position(y * stride)
                    buf.get(dst, 0, dst.size)
                }
                bo.flush()
            }.also {
                Log.i(TAG, "DNG ${m.width}x${m.height} written in ${SystemClock.uptimeMillis() - t0} ms: CFA ${m.cfa}, black " +
                        m.black.joinToString("/") { "%.1f".format(Locale.US, it) } + ", white ${m.white}, orientation ${m.orientation}, " +
                        "colour matrix ${if (raw.characteristics.get(CameraCharacteristics.SENSOR_COLOR_TRANSFORM1) != null) "from the camera" else "sRGB (none given)"}" +
                        (m.crop?.let { ", cropped to ${it[2]}x${it[3]}" } ?: "") +
                        (m.shading?.let { ", lens shading map ${it.cols}x${it.rows} as gain maps" } ?: ", no lens shading map"))
            }
        }
        uri
    } catch (e: Exception) {
        Log.w(TAG, "DNG not saved: $e")
        null
    } finally {
        raw.release()
    }

    /** The JPEG's EXIF orientation as a clockwise turn in degrees. */
    fun exifDegrees(jpeg: ByteArray): Int = try {
        when (ExifInterface(ByteArrayInputStream(jpeg)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }

    /** Turns [b] upright by [deg] and crops it to [aspect]; recycles [b] when a new one is made. */
    fun uprightCrop(b: Bitmap, deg: Int, aspect: PhotoRules.Aspect, zoom: Float = 1f): Bitmap {
        val rw = if (deg % 180 == 90) b.height else b.width
        val rh = if (deg % 180 == 90) b.width else b.height
        val c = PhotoRules.crop(rw, rh, aspect, zoom)
        if (deg == 0 && !PhotoRules.needsCrop(rw, rh, aspect, zoom)) return b
        val m = Matrix()
        m.postRotate(deg.toFloat())
        // the crop, in the unturned picture's coordinates
        val src = when (deg) {
            90 -> Rect(c[1], b.height - c[0] - c[2], c[1] + c[3], b.height - c[0])
            180 -> Rect(b.width - c[0] - c[2], b.height - c[1] - c[3], b.width - c[0], b.height - c[1])
            270 -> Rect(b.width - c[1] - c[3], c[0], b.width - c[1], c[0] + c[2])
            else -> Rect(c[0], c[1], c[0] + c[2], c[1] + c[3])
        }
        val out = Bitmap.createBitmap(b, src.left, src.top, src.width(), src.height(), m, true)
        if (out !== b) b.recycle()
        return out
    }

    /** Saves the camera's [jpeg] as [format] with [aspect]'s shape: a JPEG that needs no crop is
     *  saved as the camera made it (no second compression, its EXIF kept). */
    fun saveProcessed(c: Context, jpeg: ByteArray, name: String, format: PhotoRules.Format, aspect: PhotoRules.Aspect, quality: Int,
                      zoom: Float = DigitalZoom.factor): Uri? {
        val still = format.still ?: return null
        return try {
            val deg = exifDegrees(jpeg)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, bounds)
            val rw = if (deg % 180 == 90) bounds.outHeight else bounds.outWidth
            val rh = if (deg % 180 == 90) bounds.outWidth else bounds.outHeight
            if (still == Formats.Still.JPEG && !PhotoRules.needsCrop(rw, rh, aspect, zoom))
                return StillWriter.save(c, name, still) { it.write(jpeg) }
            val b = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
            // the chosen format's encoder gave nothing (#338): the camera's own JPEG is kept
            if (zoom > 1.001f) Log.i(TAG, String.format(java.util.Locale.US, "photo %s: Reelmark's zoom %.1fx cropped on saving (#498)", name, zoom))
            saveBitmap(c, uprightCrop(b, deg, aspect, zoom), name, still, quality) ?: run {
                Log.w(TAG, "photo $name: ${format.title} couldn't be written; the camera's JPEG is saved instead")
                if (still == Formats.Still.JPEG) null else StillWriter.save(c, name, Formats.Still.JPEG) { it.write(jpeg) }
            }
        } catch (e: Throwable) {
            Log.w(TAG, "photo $name (${format.title}) not saved: $e")
            null
        }
    }

    /** Encodes and saves [b] (recycled after). */
    fun saveBitmap(c: Context, b: Bitmap, name: String, still: Formats.Still, quality: Int): Uri? = try {
        // a format too slow on this phone is saved as JPEG (0.5.2)
        val s = StillSpeed.usable(still)
        if (s != still) Log.i(TAG, "photo $name: ${still.title} is too slow on this phone, saved as ${s.title}")
        val bytes = if (failEncodeForTest && s != Formats.Still.JPEG) null else StillWriter.encode(b, s, quality)
        when {
            bytes != null -> StillWriter.save(c, name, s) { it.write(bytes) }
            // the chosen format couldn't be written (#356): an HDR's fusion or a long exposure isn't
            // lost, it is saved as JPEG
            s != Formats.Still.JPEG -> {
                Log.w(TAG, "photo $name: ${s.title} couldn't be written; saved as JPEG instead (#356)")
                StillWriter.encode(b, Formats.Still.JPEG, quality)?.let { data -> StillWriter.save(c, name, Formats.Still.JPEG) { it.write(data) } }
            }
            else -> null
        }
    } finally {
        b.recycle()
    }

    /** Debug builds' test hook (fail_encoder): every format but JPEG fails to encode (#356). */
    @Volatile var failEncodeForTest = false

    /** Fuses the bracket [jpegs] into one HDR picture (ExposureFusion), band by band so only a
     *  few rows of each frame are in memory at once; upright and cropped to [aspect]. */
    /** What a saved picture is (1.3.2, #506). */
    enum class Kind { PROCESSED, FUSED, DNG }

    /** How much of Reelmark's zoom [zoom] a picture of [kind] is cropped by: a processed picture and a fused HDR as the
     *  preview showed them, a DNG not at all (the camera's RAW keeps the sensor's whole frame). Pure; unit-tested. */
    fun zoomFor(kind: Kind, zoom: Float): Float = if (kind == Kind.DNG) 1f else zoom

    fun fuseHdr(jpegs: List<ByteArray>, aspect: PhotoRules.Aspect, zoom: Float = DigitalZoom.factor): Bitmap? {
        if (jpegs.size < 2) return null
        val t0 = SystemClock.uptimeMillis()
        // the three-argument form is Android 12+; Android 11 has only the older one (lint NewApi)
        val decoders = jpegs.map {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) BitmapRegionDecoder.newInstance(it, 0, it.size)
            else @Suppress("DEPRECATION") BitmapRegionDecoder.newInstance(it, 0, it.size, false)
        }
        try {
            val w = decoders[0].width
            val h = decoders[0].height
            if (decoders.any { it.width != w || it.height != h }) {
                Log.w(TAG, "HDR: the frames differ in size")
                return null
            }
            // the grid from quarter-size copies (each grid cell is 4x4 of their pixels), read as
            // pixel arrays: a getPixel call per sample took seconds at 16 MP (0.5.2)
            val sample = 4
            val smalls = jpegs.map { j ->
                val s = BitmapFactory.decodeByteArray(j, 0, j.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
                val px = IntArray(s.width * s.height)
                s.getPixels(px, 0, s.width, 0, 0, s.width, s.height)
                Triple(px, s.width, s.height).also { s.recycle() }
            }
            val tDecode = SystemClock.uptimeMillis()
            val plan = ExposureFusion.plan(w, h, smalls.map { (px, sw, sh) -> ExposureFusion.PixelAt { x, y -> px[minOf(y / sample, sh - 1) * sw + minOf(x / sample, sw - 1)] } })
            val tPlan = SystemClock.uptimeMillis()
            val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            // bands of a few hundred rows (a region decode skips down from the top each time, so
            // fewer, larger bands cost less), each fused on all cores
            val threads = HdrRules.threads(Runtime.getRuntime().availableProcessors())
            val band = HdrRules.bandRows(w, jpegs.size)
            val pool = java.util.concurrent.Executors.newFixedThreadPool(threads)
            var decodeMs = 0L
            var fuseMs = 0L
            try {
                var y0 = 0
                while (y0 < h) {
                    val y1 = minOf(h, y0 + band)
                    val d0 = SystemClock.uptimeMillis()
                    val parts = decoders.map { dec ->
                        val b = dec.decodeRegion(Rect(0, y0, w, y1), null)
                        IntArray(w * (y1 - y0)).also { b.getPixels(it, 0, w, 0, 0, w, y1 - y0); b.recycle() }
                    }
                    val f0 = SystemClock.uptimeMillis()
                    decodeMs += f0 - d0
                    val fused = IntArray(w * (y1 - y0))
                    val per = (y1 - y0 + threads - 1) / threads
                    (0 until threads).map { t ->
                        pool.submit {
                            val rows = List(parts.size) { IntArray(w) }
                            val row = IntArray(w)
                            for (y in y0 + t * per until minOf(y1, y0 + (t + 1) * per)) {
                                val off = (y - y0) * w
                                parts.forEachIndexed { k, p -> System.arraycopy(p, off, rows[k], 0, w) }
                                ExposureFusion.fuseRow(y, rows, plan, row)
                                System.arraycopy(row, 0, fused, off, w)
                            }
                        }
                    }.forEach { it.get() }
                    out.setPixels(fused, 0, w, 0, y0, w, y1 - y0)
                    fuseMs += SystemClock.uptimeMillis() - f0
                    y0 = y1
                }
            } finally {
                pool.shutdown()
            }
            val t1 = SystemClock.uptimeMillis()
            // zoomed as the preview showed it, like the frames kept beside it (1.3.2, #506)
            val turned = uprightCrop(out, exifDegrees(jpegs[0]), aspect, zoomFor(Kind.FUSED, zoom))
            Log.i(TAG, "HDR: ${jpegs.size} exposures of ${w}x$h fused in ${SystemClock.uptimeMillis() - t0} ms (small copies ${tDecode - t0}, " +
                    "grid ${tPlan - tDecode}, band decode $decodeMs, fusion $fuseMs on $threads threads in bands of $band rows, " +
                    "upright ${SystemClock.uptimeMillis() - t1})")
            return turned
        } finally {
            decoders.forEach { it.recycle() }
        }
    }
}
