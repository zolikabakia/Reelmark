package app.reelmark.camera.colour

import java.io.Reader
import java.io.StringReader

/** Reads .cube LUT files (the plain-text format most grading tools export): 3D tables
 *  (LUT_3D_SIZE) and per-channel 1D tables (LUT_1D_SIZE), with DOMAIN_MIN / DOMAIN_MAX or the
 *  older LUT_*_INPUT_RANGE. Never throws on a bad file: it returns [Result.Bad] with the reason.
 *  A table whose domain isn't 0..1 is resampled so Reelmark's 0..1 signal looks it up at its own
 *  value within that domain (inputs outside it take the nearest edge).
 *
 *  The text is read line by line from a [Reader] and never held whole: a line longer than
 *  [MAX_LINE] or a file longer than [MAX_BYTES] is refused as soon as it is seen, so a hostile
 *  file (one endless line, tens of MB) costs a few KB, not the heap (#167). A leading byte-order
 *  mark is skipped (#173). */
object CubeParser {
    /** The largest file accepted: a 65-point table with long numbers is about 16 MB of text. */
    const val MAX_BYTES = 24L * 1024 * 1024
    /** The longest line accepted (a row is three numbers; a TITLE is short). */
    const val MAX_LINE = 1024
    const val MAX_1D = 65536

    sealed class Result {
        class Good(val lut: Lut, val oneD: Boolean, val title: String) : Result()
        class Bad(val why: String) : Result()
    }

    fun parse(text: CharSequence, name: String): Result = parse(StringReader(text.toString()), name)

    /** Parses from [r] (not closed here). */
    fun parse(r: Reader, name: String): Result = try {
        parseOrThrow(Lines(r), name)
    } catch (e: OutOfMemoryError) {
        Result.Bad("too large to load")
    } catch (e: java.io.IOException) {
        Result.Bad("can't be read")
    } catch (e: RuntimeException) {
        Result.Bad(e.message ?: "unreadable")
    }

    private fun bad(why: String): Nothing = throw IllegalArgumentException(why)

    /** Lines from a Reader, each at most [MAX_LINE] characters, the whole at most [MAX_BYTES];
     *  a leading U+FEFF is dropped; "\n", "\r\n" and "\r" end a line. */
    private class Lines(private val r: Reader) {
        private val buf = CharArray(8192)
        private var pos = 0
        private var end = 0
        private var total = 0L
        private var first = true
        private var lastCr = false
        private val sb = StringBuilder(64)

        private fun fill(): Boolean {
            end = r.read(buf)
            pos = 0
            if (end <= 0) return false
            total += end
            if (total > MAX_BYTES) bad("larger than ${MAX_BYTES / (1024 * 1024)} MB")
            return true
        }

        /** The next line, or null at the end. */
        fun next(): String? {
            sb.setLength(0)
            var any = false
            while (true) {
                if (pos >= end && !fill()) return if (any) sb.toString() else null
                val c = buf[pos++]
                if (first) {
                    first = false
                    if (c == '\uFEFF') continue
                }
                if (lastCr) {
                    lastCr = false
                    if (c == '\n') continue   // the "\n" of a "\r\n"
                }
                any = true
                when (c) {
                    '\n' -> return sb.toString()
                    '\r' -> {
                        lastCr = true
                        return sb.toString()
                    }
                    else -> {
                        if (sb.length >= MAX_LINE) bad("a line longer than $MAX_LINE characters")
                        sb.append(c)
                    }
                }
            }
        }
    }

    private fun parseOrThrow(lines: Lines, name: String): Result {
        var size3 = 0
        var size1 = 0
        var title = name
        val lo = doubleArrayOf(0.0, 0.0, 0.0)
        val hi = doubleArrayOf(1.0, 1.0, 1.0)
        var values: FloatArray? = null
        var count = 0
        var lineNo = 0
        while (true) {
            val raw = lines.next() ?: break
            lineNo++
            val line = raw.substringBefore('#').trim()
            if (line.isEmpty()) continue
            val parts = line.split(' ', '\t').filter { it.isNotEmpty() }
            val key = parts[0]
            if (key[0].isLetter()) {
                if (values != null && count > 0) bad("line $lineNo: '$key' after the table data")
                when (key.uppercase()) {
                    "TITLE" -> title = line.substringAfter(key).trim().trim('"').ifEmpty { name }.take(80)
                    "LUT_3D_SIZE" -> size3 = int(parts, lineNo)
                    "LUT_1D_SIZE" -> size1 = int(parts, lineNo)
                    "DOMAIN_MIN" -> three(parts, lineNo, lo)
                    "DOMAIN_MAX" -> three(parts, lineNo, hi)
                    "LUT_3D_INPUT_RANGE", "LUT_1D_INPUT_RANGE" -> {
                        if (parts.size != 3) bad("line $lineNo: $key needs two numbers")
                        val a = num(parts[1], lineNo)
                        val b = num(parts[2], lineNo)
                        lo.fill(a); hi.fill(b)
                    }
                    else -> Unit   // other keywords (LUT_IN_VIDEO_RANGE ...) don't change the data
                }
                continue
            }
            if (values == null) {
                if (size3 != 0 && size1 != 0) bad("both a 1D and a 3D size")
                if (size3 != 0 && size3 !in Lut.MIN_SIZE..Lut.MAX_SIZE) bad("3D size $size3 (2..${Lut.MAX_SIZE} are read)")
                if (size1 != 0 && size1 !in 2..MAX_1D) bad("1D size $size1 (2..$MAX_1D are read)")
                values = when {
                    size3 != 0 -> FloatArray(size3 * size3 * size3 * 3)
                    size1 != 0 -> FloatArray(size1 * 3)
                    else -> bad("no LUT_3D_SIZE or LUT_1D_SIZE before the data")
                }
            }
            if (parts.size != 3) bad("line $lineNo: a table row needs three numbers")
            if (count + 3 > values.size) bad("more rows than the size says")
            for (p in parts) values[count++] = num(p, lineNo).toFloat()
        }
        val v = values ?: bad("no table data")
        if (count != v.size) bad("${count / 3} rows, ${v.size / 3} expected")
        for (i in 0..2) if (!(hi[i] > lo[i])) bad("DOMAIN_MAX must be above DOMAIN_MIN")
        val domainIsUnit = lo.all { it == 0.0 } && hi.all { it == 1.0 }
        return if (size3 != 0) {
            val lut = Lut(title, size3, v)
            Result.Good(if (domainIsUnit) lut else rescale(lut, lo, hi), false, title)
        } else {
            val lut = Lut.from1d(title, v)
            Result.Good(if (domainIsUnit) lut else rescale(lut, lo, hi), true, title)
        }
    }

    /** A table defined over [lo, hi] made into one over 0..1 (Reelmark's signal range). */
    private fun rescale(src: Lut, lo: DoubleArray, hi: DoubleArray): Lut {
        val o = FloatArray(3)
        return Lut.of(src.name, src.size) { r, g, b, out ->
            fun map(v: Double, i: Int) = ((v - lo[i]) / (hi[i] - lo[i])).toFloat()
            src.sample(map(r, 0), map(g, 1), map(b, 2), Lut.Interp.TETRAHEDRAL, o)
            for (i in 0..2) out[i] = o[i].toDouble()
        }
    }

    private fun int(parts: List<String>, line: Int): Int {
        if (parts.size != 2) bad("line $line: ${parts[0]} needs one number")
        return parts[1].toIntOrNull() ?: bad("line $line: '${parts[1]}' is not a whole number")
    }

    private fun three(parts: List<String>, line: Int, into: DoubleArray) {
        if (parts.size != 4) bad("line $line: ${parts[0]} needs three numbers")
        for (i in 0..2) into[i] = num(parts[i + 1], line)
    }

    private fun num(s: String, line: Int): Double {
        val d = s.toDoubleOrNull() ?: bad("line $line: '$s' is not a number")
        if (d.isNaN() || d.isInfinite() || d < -1e6 || d > 1e6) bad("line $line: '$s' is out of range")
        return d
    }
}
