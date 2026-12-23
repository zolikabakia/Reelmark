package app.reelmark.camera

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import kotlin.math.roundToLong

/** Reelmark's own DNG writer (#273, #262): an uncompressed Bayer DNG (TIFF, little-endian, one
 *  strip) from the camera's RAW16 picture, with the camera's own black and white levels, colour
 *  matrices, neutral point and orientation. Android's DngCreator is not used: it refused the
 *  emulator's RAW metadata, and the test phone saved 0 of 3 DNGs. Plain Kotlin, unit-tested; the
 *  values come from the camera in PhotoSaver. */
object DngWriter {
    /** One picture's description. Matrices are 3x3, row-major; null leaves the tag out (a
     *  colour matrix is always written: ColorMatrix1 falls back to sRGB's). */
    class Meta(
        val width: Int,
        val height: Int,
        /** Android's colour filter arrangement: 0 RGGB, 1 GRBG, 2 GBRG, 3 BGGR. */
        val cfa: Int,
        /** Black level of each of the 2x2 pattern's pixels, row-major. */
        val black: FloatArray,
        val white: Int,
        val colorMatrix1: DoubleArray? = null,
        val colorMatrix2: DoubleArray? = null,
        val forwardMatrix1: DoubleArray? = null,
        val forwardMatrix2: DoubleArray? = null,
        val calibration1: DoubleArray? = null,
        val calibration2: DoubleArray? = null,
        /** EXIF light source numbers (as Android gives them); 0 = unknown. */
        val illuminant1: Int = 21,
        val illuminant2: Int = 0,
        val asShotNeutral: DoubleArray? = null,
        /** TIFF orientation 1-8. */
        val orientation: Int = 1,
        val make: String = "Android",
        val model: String = "Camera",
        val software: String = "Reelmark",
        val dateTime: String = "",
        val exposureNs: Long = 0,
        val iso: Int = 0,
        val fNumber: Float = 0f,
        val focalMm: Float = 0f,
        /** The part of the picture to show: left, top, width, height (DefaultCrop); null = all. */
        val crop: IntArray? = null,
        /** The sensor's active area inside the picture: top, left, bottom, right; null = all. */
        val activeArea: IntArray? = null,
        val baselineExposure: Double = 0.0,
        /** The capture's lens shading map (#337): RAW_SENSOR data isn't corrected for the lens's
         *  fall-off, so a DNG reader applies it as gain maps; null = none given. */
        val shading: Shading? = null,
    )

    /** A lens shading map: [rows] x [cols] points over the active area, four gains a point in the
     *  camera's order (red, green on the red rows, green on the blue rows, blue), row-major. */
    class Shading(val cols: Int, val rows: Int, val gains: FloatArray)

    /** Where each Bayer channel (red, green on even rows, green on odd rows, blue) sits in the 2x2
     *  pattern of [cfa]: row and column offsets. */
    fun channelOffsets(cfa: Int): Array<IntArray> = when (cfa) {
        1 -> arrayOf(intArrayOf(0, 1), intArrayOf(0, 0), intArrayOf(1, 1), intArrayOf(1, 0))   // GRBG
        2 -> arrayOf(intArrayOf(1, 0), intArrayOf(0, 0), intArrayOf(1, 1), intArrayOf(0, 1))   // GBRG
        3 -> arrayOf(intArrayOf(1, 1), intArrayOf(0, 1), intArrayOf(1, 0), intArrayOf(0, 0))   // BGGR
        else -> arrayOf(intArrayOf(0, 0), intArrayOf(0, 1), intArrayOf(1, 0), intArrayOf(1, 1)) // RGGB
    }

    /** OpcodeList2 (tag 51009, #337): one GainMap opcode (DNG 1.3) per Bayer channel, applied by
     *  the reader to the raw values over [area] (top, left, bottom, right), each channel's pixels
     *  every second row and column from its place in the pattern. Big-endian, as the DNG spec
     *  writes opcode lists in any file. Pure; unit-tested. */
    fun opcodeList2(s: Shading, activeArea: IntArray?, width: Int, height: Int, cfa: Int): ByteArray {
        // OpcodeList2 applies after the crop to the active area: the maps' rectangle is in the
        // active area's own coordinates, from (0, 0), as Android's DNG writer gives it (#358)
        val area = activeArea?.let { intArrayOf(0, 0, it[2] - it[0], it[3] - it[1]) } ?: intArrayOf(0, 0, height, width)
        val n = s.rows * s.cols
        val b = java.nio.ByteBuffer.allocate(4 + 4 * (16 + 76 + 4 * n)).order(java.nio.ByteOrder.BIG_ENDIAN)
        b.putInt(4)
        val offsets = channelOffsets(cfa)
        for (ch in 0 until 4) {
            b.putInt(9)              // GainMap
            b.putInt(0x01030000)     // DNG 1.3
            b.putInt(1)              // optional: a reader that can't apply it may skip it
            b.putInt(76 + 4 * n)
            b.putInt(area[0] + offsets[ch][0]); b.putInt(area[1] + offsets[ch][1]); b.putInt(area[2]); b.putInt(area[3])
            b.putInt(0); b.putInt(1)   // plane 0 of 1
            b.putInt(2); b.putInt(2)   // every second row and column
            b.putInt(s.rows); b.putInt(s.cols)
            b.putDouble(1.0 / maxOf(1, s.rows - 1)); b.putDouble(1.0 / maxOf(1, s.cols - 1))
            b.putDouble(0.0); b.putDouble(0.0)
            b.putInt(1)                // map planes
            for (i in 0 until n) b.putFloat(s.gains[i * 4 + ch])
        }
        return b.array()
    }

    /** sRGB (D65) to XYZ's inverse, the camera's matrix when it gives none. */
    val SRGB_FROM_XYZ = doubleArrayOf(
            3.2406, -1.5372, -0.4986,
            -0.9689, 1.8758, 0.0415,
            0.0557, -0.2040, 1.0570)

    /** The camera's neutral point scaled so green is 1, as DNG readers expect; null when it can't
     *  be (no green, or a value that isn't a number). */
    fun normalNeutral(n: DoubleArray): DoubleArray? {
        if (n.size != 3 || n[1] <= 0 || n.any { it.isNaN() || it <= 0 }) return null
        return DoubleArray(3) { n[it] / n[1] }
    }

    /** The 2x2 colour pattern as DNG writes it (0 red, 1 green, 2 blue), row-major. */
    fun cfaPattern(cfa: Int): ByteArray = when (cfa) {
        1 -> byteArrayOf(1, 0, 2, 1)
        2 -> byteArrayOf(1, 2, 0, 1)
        3 -> byteArrayOf(2, 1, 1, 0)
        else -> byteArrayOf(0, 1, 1, 2)
    }

    /** TIFF orientation for a picture to be turned [degrees] clockwise to stand upright,
     *  mirrored first for a front camera's mirror view. */
    fun orientationFor(degrees: Int, mirrored: Boolean): Int = when (((degrees % 360) + 360) % 360) {
        90 -> if (mirrored) 7 else 6
        180 -> if (mirrored) 4 else 3
        270 -> if (mirrored) 5 else 8
        else -> if (mirrored) 2 else 1
    }

    private sealed class V(val type: Int, val count: Int) {
        class Bytes(val v: ByteArray) : V(1, v.size)
        class Ascii(val s: String) : V(2, s.toByteArray(Charsets.US_ASCII).size + 1)
        class Shorts(val v: IntArray) : V(3, v.size)
        class Longs(val v: LongArray) : V(4, v.size)
        class Rationals(val v: LongArray) : V(5, v.size / 2)
        class SRationals(val v: LongArray) : V(10, v.size / 2)
        class Undefined(val v: ByteArray) : V(7, v.size)
    }

    private fun bytesOf(v: V): ByteArray {
        val b = ByteArrayOutputStream()
        fun le16(x: Int) { b.write(x and 0xFF); b.write((x ushr 8) and 0xFF) }
        fun le32(x: Long) { for (i in 0 until 4) b.write(((x ushr (8 * i)) and 0xFF).toInt()) }
        when (v) {
            is V.Bytes -> b.write(v.v)
            is V.Ascii -> { b.write(v.s.toByteArray(Charsets.US_ASCII)); b.write(0) }
            is V.Shorts -> v.v.forEach(::le16)
            is V.Longs -> v.v.forEach(::le32)
            is V.Rationals -> v.v.forEach(::le32)
            is V.SRationals -> v.v.forEach(::le32)
            is V.Undefined -> b.write(v.v)
        }
        return b.toByteArray()
    }

    /** Signed rationals with denominator 10000 (4 decimals, as cameras give them). */
    private fun srats(m: DoubleArray) = V.SRationals(LongArray(m.size * 2) { i ->
        if (i % 2 == 0) (m[i / 2] * 10000).roundToLong() and 0xFFFFFFFFL else 10000L })

    private fun rats(m: DoubleArray, den: Long = 10000L) = V.Rationals(LongArray(m.size * 2) { i ->
        if (i % 2 == 0) maxOf(0L, (m[i / 2] * den).roundToLong()) else den })

    /** The tags, ascending as TIFF wants; the strip offset (273) is filled in by [header]. */
    private fun tags(m: Meta): List<Pair<Int, V>> {
        val t = ArrayList<Pair<Int, V>>()
        val stripBytes = m.width.toLong() * m.height * 2
        t += 254 to V.Longs(longArrayOf(0))
        t += 256 to V.Longs(longArrayOf(m.width.toLong()))
        t += 257 to V.Longs(longArrayOf(m.height.toLong()))
        t += 258 to V.Shorts(intArrayOf(16))
        t += 259 to V.Shorts(intArrayOf(1))
        t += 262 to V.Shorts(intArrayOf(32803))   // colour filter array
        t += 271 to V.Ascii(m.make)
        t += 272 to V.Ascii(m.model)
        t += 273 to V.Longs(longArrayOf(0))
        t += 274 to V.Shorts(intArrayOf(m.orientation.coerceIn(1, 8)))
        t += 277 to V.Shorts(intArrayOf(1))
        t += 278 to V.Longs(longArrayOf(m.height.toLong()))
        t += 279 to V.Longs(longArrayOf(stripBytes))
        t += 284 to V.Shorts(intArrayOf(1))
        t += 305 to V.Ascii(m.software)
        if (m.dateTime.length == 19) t += 306 to V.Ascii(m.dateTime)
        t += 33421 to V.Shorts(intArrayOf(2, 2))
        t += 33422 to V.Bytes(cfaPattern(m.cfa))
        if (m.exposureNs > 0) t += 33434 to V.Rationals(longArrayOf(m.exposureNs / 1000, 1_000_000))
        if (m.fNumber > 0) t += 33437 to rats(doubleArrayOf(m.fNumber.toDouble()), 100)
        if (m.iso > 0) t += 34855 to V.Shorts(intArrayOf(m.iso.coerceAtMost(65535)))
        if (m.focalMm > 0) t += 37386 to rats(doubleArrayOf(m.focalMm.toDouble()), 100)
        t += 50706 to V.Bytes(byteArrayOf(1, 4, 0, 0))
        t += 50707 to V.Bytes(byteArrayOf(1, 1, 0, 0))
        t += 50708 to V.Ascii("${m.make} ${m.model}")
        t += 50713 to V.Shorts(intArrayOf(2, 2))
        t += 50714 to rats(DoubleArray(4) { m.black.getOrElse(it) { 0f }.toDouble() }, 100)
        t += 50717 to V.Longs(longArrayOf(m.white.toLong()))
        m.crop?.let {
            t += 50719 to V.Longs(longArrayOf(it[0].toLong(), it[1].toLong()))
            t += 50720 to V.Longs(longArrayOf(it[2].toLong(), it[3].toLong()))
        }
        t += 50721 to srats(m.colorMatrix1 ?: SRGB_FROM_XYZ)
        m.colorMatrix2?.let { t += 50722 to srats(it) }
        m.calibration1?.let { t += 50723 to srats(it) }
        m.calibration2?.let { t += 50724 to srats(it) }
        m.asShotNeutral?.let { t += 50728 to rats(it) }
        t += 50730 to srats(doubleArrayOf(m.baselineExposure))
        t += 50778 to V.Shorts(intArrayOf(m.illuminant1.coerceIn(0, 65535)))
        if (m.colorMatrix2 != null && m.illuminant2 > 0) t += 50779 to V.Shorts(intArrayOf(m.illuminant2))
        m.activeArea?.let { a -> t += 50829 to V.Longs(LongArray(4) { a[it].toLong() }) }
        m.forwardMatrix1?.let { t += 50964 to srats(it) }
        m.forwardMatrix2?.let { if (m.colorMatrix2 != null) t += 50965 to srats(it) }
        // the lens's fall-off, corrected by the reader (#337)
        m.shading?.takeIf { it.rows > 0 && it.cols > 0 && it.gains.size >= it.rows * it.cols * 4 }?.let { s ->
            t += 51009 to V.Undefined(opcodeList2(s, m.activeArea, m.width, m.height, m.cfa))
        }
        return t.sortedBy { it.first }
    }

    /** Everything before the pixels: the TIFF header, one IFD and its values. The pixels
     *  (width x height little-endian 16-bit samples) follow at once. */
    fun header(m: Meta): ByteArray {
        val tags = tags(m)
        val ifdSize = 2 + tags.size * 12 + 4
        val extra = ByteArrayOutputStream()
        val offsets = IntArray(tags.size) { -1 }
        val vals = tags.map { bytesOf(it.second) }
        for (i in tags.indices) {
            if (vals[i].size > 4) {
                if ((8 + ifdSize + extra.size()) % 2 == 1) extra.write(0)
                offsets[i] = 8 + ifdSize + extra.size()
                extra.write(vals[i])
            }
        }
        if ((8 + ifdSize + extra.size()) % 2 == 1) extra.write(0)
        val strip = 8 + ifdSize + extra.size()
        val out = ByteArrayOutputStream(strip)
        fun le16(x: Int) { out.write(x and 0xFF); out.write((x ushr 8) and 0xFF) }
        fun le32(x: Long) { for (i in 0 until 4) out.write(((x ushr (8 * i)) and 0xFF).toInt()) }
        out.write('I'.code); out.write('I'.code); le16(42); le32(8)
        le16(tags.size)
        for (i in tags.indices) {
            val (tag, v) = tags[i]
            le16(tag); le16(v.type); le32(v.count.toLong())
            when {
                tag == 273 -> le32(strip.toLong())
                offsets[i] >= 0 -> le32(offsets[i].toLong())
                else -> { out.write(vals[i]); repeat(4 - vals[i].size) { out.write(0) } }
            }
        }
        le32(0)   // no next IFD
        out.write(extra.toByteArray())
        return out.toByteArray()
    }

    /** Writes the DNG: the header, then each row of pixels as [row] fills it ([width] x 2 bytes,
     *  little-endian). */
    fun write(out: OutputStream, m: Meta, row: (y: Int, dst: ByteArray) -> Unit) {
        out.write(header(m))
        val buf = ByteArray(m.width * 2)
        for (y in 0 until m.height) {
            row(y, buf)
            out.write(buf)
        }
    }
}
