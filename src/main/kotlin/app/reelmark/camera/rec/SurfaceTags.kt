package app.reelmark.camera.rec

import android.util.Log
import android.view.Surface

/** The colour data space of an encoder's input surface (0.5.2): an EGL window surface leaves it
 *  "unknown", so the encoder picks its own default, and for a 4K picture that was BT.2020
 *  primaries on an 8-bit BT.709 clip (real-phone run 3). Reelmark's 8-bit clips are BT.709, and
 *  say so. Through Reelmark's own small native helper (src/main/cpp/rmsurface.cc, the NDK's
 *  window API; Android's Java API can't set it). */
object SurfaceTags {
    private const val TAG = "SurfaceTags"

    /** ADATASPACE_BT709: BT.709 primaries and matrix, its transfer, limited range. */
    const val BT709 = 281083904

    /** ADATASPACE_BT601_625: only for the debug test hook that shows the tag reaches the encoder. */
    const val BT601_625 = 281149440

    /** Debug builds' test hook (surface_dataspace): this data space instead of BT.709, so a test
     *  can see the encoder follows the surface's tag (0 = off). */
    @Volatile var forTest = 0

    /** Loaded at the first tag, not when the test hooks are reset (unit tests have no library). */
    val loaded: Boolean by lazy {
        try {
            System.loadLibrary("rmsurface")
            true
        } catch (e: Throwable) {
            Log.w(TAG, "surface helper not loaded: clips keep the encoder's own colour tags", e)
            false
        }
    }

    @JvmStatic
    private external fun setDataSpace(surface: Surface, dataSpace: Int): Int

    @JvmStatic
    private external fun getDataSpace(surface: Surface): Int

    /** Tags [s] (an encoder's input surface, after its EGL surface is made) as BT.709; true if done. */
    fun bt709(s: Surface): Boolean {
        if (!loaded) return false
        val ds = if (forTest != 0) forTest else BT709
        return try {
            val r = setDataSpace(s, ds)
            if (r != 0) Log.w(TAG, "the encoder surface's data space wasn't set ($r)")
            else Log.i(TAG, "encoder surface tagged ${if (ds == BT709) "BT.709" else "0x" + Integer.toHexString(ds)} " +
                    "(now 0x${Integer.toHexString(getDataSpace(s))})")
            r == 0
        } catch (e: Throwable) {
            Log.w(TAG, "the encoder surface's data space can't be set", e)
            false
        }
    }
}
