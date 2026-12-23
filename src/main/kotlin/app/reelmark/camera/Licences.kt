package app.reelmark.camera

/** Everything shipped inside the APK and the licence text that goes with it (Settings > About >
 *  Open-source licences, #172). The texts are copied into the APK's assets/licences/ by the
 *  copyLicences task in build.gradle from [source]; a unit test checks each source is there. */
internal object Licences {
    class Entry(val name: String, val what: String, val licence: String, val asset: String, val source: String)

    val ALL = listOf(
            Entry("Reelmark and Open Camera", "the app; its camera engine is Open Camera by Mark Harman and contributors",
                    "GNU General Public License version 3", "gpl-3.0.txt", "LICENSE"),
            Entry("libjxl", "JPEG XL stills (the JPEG XL Project Authors)", "BSD 3-Clause, with a patent grant",
                    "libjxl.txt", "third_party/libjxl/LICENSE"),
            Entry("libjxl patent grant", "Google's additional patent rights grant for libjxl", "Patent grant",
                    "libjxl-patents.txt", "third_party/libjxl/PATENTS"),
            Entry("Highway", "fast vector code inside libjxl (Google)", "Apache License 2.0",
                    "apache-2.0.txt", "third_party/libjxl/third_party/highway/LICENSE"),
            Entry("Brotli", "compression inside libjxl (the Brotli Authors)", "MIT",
                    "brotli.txt", "third_party/libjxl/third_party/brotli/LICENSE"),
            Entry("skcms", "colour profiles inside libjxl (Google)", "BSD 3-Clause",
                    "skcms.txt", "third_party/libjxl/third_party/skcms/LICENSE"),
            Entry("Kotlin standard library", "the language library Reelmark's own code uses (JetBrains and contributors)",
                    "Apache License 2.0", "apache-2.0.txt", "third_party/libjxl/third_party/highway/LICENSE"),
    )

    private val ITEM = Regex("^(\\d+\\.|\\([a-z0-9]\\)|[a-z]\\)|-|\\*)\\s")

    /** [text] with its hard line breaks inside paragraphs joined (blank lines and numbered or
     *  bulleted lines start a new one; skcms's "//" comment marks are dropped), so it wraps to
     *  any screen width. */
    fun paragraphs(text: String): String {
        val out = StringBuilder()
        for (line in text.replace("\r\n", "\n").lines()) {
            val stripped = line.trim().removePrefix("//").trim()
            val startsNew = ITEM.containsMatchIn(stripped)
            if (stripped.isEmpty()) {
                if (out.isNotEmpty() && !out.endsWith("\n\n")) out.append("\n\n")
                continue
            }
            if (out.isNotEmpty() && !out.endsWith("\n")) out.append(if (startsNew) "\n" else " ")
            out.append(stripped)
        }
        return out.toString().trim()
    }

    /** The text of [e] from the APK's assets, or a short note if it can't be read. */
    fun text(c: android.content.Context, e: Entry): String = try {
        c.assets.open("licences/" + e.asset).bufferedReader(Charsets.UTF_8).use { it.readText() }
    } catch (_: Exception) {
        "The licence text isn't in this build."
    }
}
