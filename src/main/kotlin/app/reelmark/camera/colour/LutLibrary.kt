package app.reelmark.camera.colour

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File

/** Every LUT the person can choose: Reelmark's generated looks ("b:<id>") and imported .cube
 *  files kept in the app's own storage ("f:<file name>", files/luts/). Nothing leaves the phone:
 *  files come in through the system file picker and are copied, never linked. */
object LutLibrary {
    class Entry(val id: String, val title: String, val builtIn: Boolean, val bytes: Long)

    private var dir: File? = null
    private val cache = LinkedHashMap<String, Lut>(4, 0.75f, true)

    fun init(c: Context) {
        if (dir == null) dir = File(c.filesDir, "luts").apply { mkdirs() }
    }

    /** Temp files of imports cut short (the app was stopped mid-copy): never listed, removed
     *  here, off the UI thread (Manage LUTs) (#175). */
    fun dropStaleImports() {
        // older than 10 minutes only: an import running now keeps its file
        val old = System.currentTimeMillis() - 10 * 60_000L
        dir?.listFiles { f -> f.name.startsWith(".import-") && f.name.endsWith(".tmp") && f.lastModified() < old }?.forEach { it.delete() }
    }

    /** For JVM tests: a plain folder. */
    internal fun useFolderForTests(d: File) {
        dir = d
        synchronized(cache) { cache.clear() }
    }

    fun entries(): List<Entry> {
        val builtIn = Looks.ALL.map { Entry("b:" + it.id, it.title, true, 0) }
        val files = dir?.listFiles { f -> f.isFile && f.name.endsWith(".cube", true) }.orEmpty()
                .sortedBy { it.name.lowercase() }
                .map { Entry("f:" + it.name, it.name.removeSuffix(".cube").removeSuffix(".CUBE"), false, it.length()) }
        return builtIn + files
    }

    fun title(id: String): String = when {
        id.startsWith("b:") -> Looks.find(id.substring(2))?.title ?: "?"
        id.startsWith("f:") -> id.substring(2).removeSuffix(".cube")
        else -> "None"
    }

    /** Bumped by every delete and import: a table cached under an older generation is never
     *  handed out again for a file of the same name (#186). */
    private val generation = java.util.concurrent.atomic.AtomicLong()

    /** What the cache knows a table by: built-ins by id; files by name, generation, length and
     *  modified time, so a deleted LUT's table never stands in for a new file of the same name,
     *  even if a load still running at the delete puts it back in the cache (#186). */
    internal fun identity(id: String): String {
        if (!id.startsWith("f:")) return id
        val f = fileOf(id) ?: return id
        return "$id|${generation.get()}|${f.length()}|${f.lastModified()}"
    }

    /** The table for [id], or null if it is gone or can't be read (the caller says so). Never
     *  throws, not even OutOfMemoryError: the app carries on without the LUT (#167). */
    fun load(id: String): Lut? {
        val key = identity(id)
        synchronized(cache) { cache[key]?.let { return it } }
        val lut = try {
            when {
                id.startsWith("b:") -> Looks.find(id.substring(2))?.let { Looks.lut(it) }
                id.startsWith("f:") -> fileOf(id)?.takeIf { it.isFile }?.let { f ->
                    if (f.length() > CubeParser.MAX_BYTES) null
                    else f.bufferedReader(Charsets.UTF_8).use { (CubeParser.parse(it, title(id)) as? CubeParser.Result.Good)?.lut }
                }
                else -> null
            }
        } catch (e: Throwable) {
            null
        } ?: return null
        synchronized(cache) {
            cache[key] = lut
            while (cache.size > 3) cache.remove(cache.keys.first())
        }
        return lut
    }

    private fun fileOf(id: String): File? {
        val d = dir ?: return null
        val name = id.removePrefix("f:")
        if (name.contains('/') || name.contains('\\') || name.startsWith(".")) return null
        return File(d, name)
    }

    /** Copies a picked file in after checking it parses. Returns a message for the person;
     *  [onImported] gets the new LUT's id (a failed load of that name is then forgotten, #200). */
    fun import(c: Context, uri: Uri, onImported: (String) -> Unit = {}): String {
        val d = dir ?: return "The LUT folder isn't ready"
        val cr = c.contentResolver
        var shown = "LUT"
        var size = -1L
        try {
            cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use {
                if (it.moveToFirst()) {
                    shown = it.getString(0) ?: shown
                    if (!it.isNull(1)) size = it.getLong(1)
                }
            }
        } catch (_: RuntimeException) {
            // a provider without these columns: the name stays generic
        }
        if (size > CubeParser.MAX_BYTES) return "$shown is too large for a LUT"
        return try {
            (cr.openInputStream(uri) ?: return "$shown can't be opened").use { importStream(d, shown, it, onImported) }
        } catch (e: Throwable) {   // the provider failing, or OutOfMemoryError (#167)
            "$shown can't be read"
        }
    }

    /** The import itself (JVM-testable): the bytes are copied to a hidden temp file in [d] (at
     *  most [CubeParser.MAX_BYTES]), parsed from there line by line, and renamed to a free
     *  ".cube" name only if they parse; on any failure no file is left behind (#167, #175). */
    internal fun importStream(d: File, shown: String, input: java.io.InputStream, onImported: (String) -> Unit = {}): String {
        val tmp = File(d, ".import-${System.nanoTime()}.tmp")
        try {
            var total = 0L
            tmp.outputStream().use { out ->
                val chunk = ByteArray(1 shl 16)
                while (true) {
                    val n = input.read(chunk)
                    if (n < 0) break
                    total += n
                    if (total > CubeParser.MAX_BYTES) return "$shown is too large for a LUT"
                    out.write(chunk, 0, n)
                }
                out.fd.sync()
            }
            val r = tmp.bufferedReader(Charsets.UTF_8).use { CubeParser.parse(it, shown) }
            return when (r) {
                is CubeParser.Result.Bad -> "$shown isn't a usable LUT: ${r.why}"
                is CubeParser.Result.Good -> {
                    val f = freeName(d, safeName(shown))
                    if (!tmp.renameTo(f)) return "$shown couldn't be saved"
                    generation.incrementAndGet()   // a new file may take a deleted one's name (#186)
                    onImported("f:" + f.name)
                    "Imported ${f.name.removeSuffix(".cube")} (" + (if (r.oneD) "1D" else "3D, ${r.lut.size} points") + ")"
                }
            }
        } catch (e: Throwable) {   // storage full part-way, a read error, OutOfMemoryError
            return "$shown couldn't be saved"
        } finally {
            if (tmp.exists()) tmp.delete()   // still here only if it wasn't renamed
        }
    }

    /** A plain file name ending in .cube: letters, digits, space, dot, dash, underscore. */
    internal fun safeName(shown: String): String {
        val base = shown.substringAfterLast('/').removeSuffix(".cube").removeSuffix(".CUBE")
                .map { if (it.isLetterOrDigit() || it in " ._-") it else '_' }.joinToString("")
                .trim().trimStart('.').take(60).ifEmpty { "LUT" }
        return "$base.cube"
    }

    private fun freeName(d: File, name: String): File {
        var f = File(d, name)
        var i = 2
        while (f.exists()) f = File(d, name.removeSuffix(".cube") + " $i.cube").also { i++ }
        return f
    }

    /** Why deleting LUT [id] must wait (1.1.8, #470): it is the one in use ([inUse]) and a take is
     *  being recorded ([recording]): the switch to RM 709 would grade the rest of the take
     *  differently while its notes name the deleted LUT. Null: it may go. Pure; unit-tested. */
    fun deleteRefusal(id: String, inUse: String, recording: Boolean): String? =
            if (recording && id == inUse) "Stop recording to delete the LUT in use" else null

    fun delete(id: String): Boolean {
        val f = fileOf(id) ?: return false
        generation.incrementAndGet()   // its table is never handed out again (#186)
        synchronized(cache) { cache.keys.removeAll { it == id || it.startsWith("$id|") } }
        return f.delete()
    }
}
