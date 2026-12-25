package app.reelmark.camera

import android.graphics.Bitmap
import android.os.SystemClock
import android.util.Log
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.rec.StillWriter
import java.io.ByteArrayOutputStream

/** Debug builds' timing benches (0.5.2), for work too slow on the test phone in real-phone run 3,
 *  run at that phone's picture sizes on any device; nothing is saved, the times are logged
 *  ("bench ...", tag Reelmark). Launch extra: --es bench hdr | heic | avif.
 *  - hdr: four 4624 x 3472 JPEGs two stops apart, fused as the Photo mode's HDR does;
 *  - heic / avif: a 4032 x 2268 and a 1920 x 1080 picture through [StillWriter]. */
internal object Bench {
    private const val TAG = "Reelmark"

    fun start(kind: String) {
        Thread({
            try {
                when (kind) {
                    "hdr" -> hdr()
                    "heic" -> still(Formats.Still.HEIC)
                    "avif" -> still(Formats.Still.AVIF)
                    else -> Log.w(TAG, "bench: no bench called '$kind'")
                }
            } catch (e: Throwable) {
                Log.w(TAG, "bench $kind failed: $e")
            }
        }, "rm-bench").start()
    }

    /** A test scene [w] x [h] (gradients, a bright window, dark shapes) at [ev] stops. */
    private fun scene(w: Int, h: Int, ev: Double): Bitmap {
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val row = IntArray(w)
        val gain = Math.pow(2.0, ev)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val window = x in w / 3 until w * 2 / 3 && y in h / 5 until h / 2
                val shade = if ((x / 160 + y / 160) % 5 == 0) 0.05 else 1.0
                val base = if (window) 0.9 else 0.08 + 0.25 * x / w * shade
                fun c(k: Double) = (255 * minOf(1.0, base * k * gain)).toInt().coerceIn(0, 255)
                row[x] = (0xFF shl 24) or (c(1.0) shl 16) or (c(0.85 + 0.15 * y / h) shl 8) or c(0.7)
            }
            b.setPixels(row, 0, w, 0, y, w, 1)
        }
        return b
    }

    private fun hdr() {
        val t0 = SystemClock.uptimeMillis()
        val jpegs = listOf(-3.0, -1.0, 1.0, 3.0).map { ev ->
            val b = scene(4624, 3472, ev)
            ByteArrayOutputStream().also { b.compress(Bitmap.CompressFormat.JPEG, 95, it); b.recycle() }.toByteArray()
        }
        val t1 = SystemClock.uptimeMillis()
        val out = PhotoSaver.fuseHdr(jpegs, PhotoRules.Aspect.A4_3, 1f)
        val t2 = SystemClock.uptimeMillis()
        val size = out?.let { "${it.width}x${it.height}" } ?: "none"
        val bytes = out?.let { ByteArrayOutputStream().also { s -> it.compress(Bitmap.CompressFormat.JPEG, 95, s) }.size() } ?: 0
        out?.recycle()
        Log.i(TAG, "bench hdr: 4 frames of 4624x3472 made in ${t1 - t0} ms; fused to $size in ${t2 - t1} ms; " +
                "JPEG of $bytes bytes in ${SystemClock.uptimeMillis() - t2} ms")
    }

    private fun still(f: Formats.Still) {
        for ((w, h) in listOf(4032 to 2268, 1920 to 1080)) {
            val b = scene(w, h, 0.0)
            val t0 = SystemClock.uptimeMillis()
            val bytes = StillWriter.encode(b, f, 95)
            Log.i(TAG, "bench ${f.key}: ${w}x$h in ${SystemClock.uptimeMillis() - t0} ms, ${bytes?.size ?: 0} bytes" +
                    if (bytes == null) " (failed)" else "")
            b.recycle()
        }
    }
}
