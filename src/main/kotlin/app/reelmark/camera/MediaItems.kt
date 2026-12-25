package app.reelmark.camera

/** What the Media tab lists (1.1.0, #302): clips and photos side by side. A photo is one shot: every
 *  file Reelmark saved for it under one base name (a RAW + JPEG pair, a DNG with its JPEG, a HEIC),
 *  shown as one tile and opened, shared and deleted together. Plain Kotlin, unit-tested. */
object MediaItems {
    /** One file in Pictures/Reelmark as MediaStore lists it. */
    data class PhotoFile(val id: Long, val name: String, val mime: String, val added: Long, val size: Long, val w: Int, val h: Int)

    /** One shot: its files, the one shown and opened first ([main]: a processed picture before the
     *  DNG), and a short label of what it holds ("RAW + JPEG", "JPEG", "DNG", ...). */
    data class Shot(val base: String, val files: List<PhotoFile>, val main: PhotoFile, val label: String) {
        val added get() = files.maxOf { it.added }
        val size get() = files.sumOf { it.size }
    }

    /** The list shown: all, clips only, or photos only. */
    enum class Filter(val title: String) { ALL("All"), CLIPS("Clips"), PHOTOS("Photos") }

    /** A file's name without its extension: the shot's base name. */
    fun baseOf(name: String): String = name.substringBeforeLast('.', name)

    /** A burst's pictures (..._B01, _B02, ...) are one shot (1.3.1, #496). */
    private val BURST = Regex("_B\\d{2,3}$")

    /** The name a file is grouped by: its base, less a burst picture's number. Pure; unit-tested. */
    fun groupBase(name: String): String = baseOf(name).replace(BURST, "")

    private fun isDng(f: PhotoFile) = f.mime.equals("image/x-adobe-dng", true) || f.name.endsWith(".dng", true)

    /** What a file is, in a word. */
    fun formatOf(f: PhotoFile): String = when {
        isDng(f) -> "RAW"
        f.mime.equals("image/jpeg", true) -> "JPEG"
        f.mime.contains("heic", true) || f.mime.contains("heif", true) -> "HEIC"
        f.mime.contains("avif", true) -> "AVIF"
        f.mime.contains("png", true) -> "PNG"
        f.mime.contains("webp", true) -> "WebP"
        f.mime.contains("jxl", true) -> "JPEG XL"
        else -> f.mime.substringAfter('/').uppercase()
    }

    /** Files of one shot are added within this many seconds of each other (#380). */
    const val SHOT_SECONDS = 2L

    /** A name made since 1.1.1: its time to the millisecond (..._HHmmss_SSS), unique to one capture,
     *  so its files are one shot however far apart they were saved (#403). */
    private val NEW_NAME = Regex("(^|_)\\d{6}_\\d{3}(_|$)")

    fun uniqueName(base: String): Boolean = NEW_NAME.containsMatchIn(base)

    /** The shots of [files], newest first: files with the same base name are one shot. A name in the
     *  old format (to the second, #380: two shots could share one) is split where its files were
     *  added more than [SHOT_SECONDS] apart; a new, unique name never is (1.1.2, #403: in a RAW +
     *  JPEG burst the DNGs are saved seconds after their JPEGs). */
    fun group(files: List<PhotoFile>): List<Shot> = files.groupBy { groupBase(it.name) }.flatMap { (base, fs) ->
        val byTime = fs.sortedBy { it.added }
        val runs = ArrayList<MutableList<PhotoFile>>()
        if (uniqueName(base)) runs += byTime.toMutableList()
        else for (f in byTime) {
            // an old name's files split where they are further apart in time than one shot takes
            val run = runs.lastOrNull()
            if (run != null && f.added - run.last().added <= SHOT_SECONDS) run += f else runs += mutableListOf(f)
        }
        runs.map { run ->
            val sorted = run.sortedBy { if (isDng(it)) 1 else 0 }
            val main = sorted.first()
            val kinds = sorted.map { formatOf(it) }.distinct()
            val kind = if (kinds.size == 2 && "RAW" in kinds) "RAW + " + kinds.first { it != "RAW" } else kinds.joinToString(" + ")
            // a burst says how many pictures it holds (#496)
            val pictures = run.map { baseOf(it.name) }.distinct().size
            val label = if (pictures > 1 && run.any { BURST.containsMatchIn(baseOf(it.name)) }) "Burst of $pictures, $kind" else kind
            Shot(base, sorted, main, label)
        }
    }.sortedByDescending { it.added }

    /** Whether an item ([photo] or a clip, [good] take) is shown under [filter] ([goodOnly]: the
     *  good-takes list, clips only). */
    fun shows(filter: Filter, goodOnly: Boolean, photo: Boolean, good: Boolean): Boolean = when {
        goodOnly -> !photo && good
        filter == Filter.CLIPS -> !photo
        filter == Filter.PHOTOS -> photo
        else -> true
    }

    /** The MIME type a share of these items carries: video, image, or any. */
    fun shareType(photos: Int, clips: Int): String = when {
        photos == 0 -> "video/*"
        clips == 0 -> "image/*"
        else -> "*/*"
    }

    /** What happened to one file of a clip's delete. */
    enum class Deleted { DELETED, ABSENT, ASK, FAILED }

    /** What becomes of the take's track (1.1.2, #404): deleted now when every file of the clip is
     *  gone (deleted, or already absent); after the system's confirmation when some wait for it;
     *  kept when any failed (the clip stays, so its track does). */
    enum class TrackStep { NOW, AFTER_CONFIRM, KEEP }

    fun trackStep(outcomes: List<Deleted>): TrackStep = when {
        outcomes.any { it == Deleted.FAILED } -> TrackStep.KEEP
        outcomes.any { it == Deleted.ASK } -> TrackStep.AFTER_CONFIRM
        else -> TrackStep.NOW
    }

    /** The track of each take in a delete (1.1.4, #422): judged on every part of the take deleted
     *  together ([parts]: take name and that part's outcomes), so one part that stays keeps the track. */
    fun trackSteps(parts: List<Pair<String, List<Deleted>>>): Map<String, TrackStep> =
            parts.groupBy({ it.first }, { it.second }).mapValues { (_, lists) -> trackStep(lists.flatten()) }

    /** The key of a photo item in the list (clips use their own MediaStore id): negative, so the
     *  two tables' ids never collide. */
    fun photoKey(id: Long): Long = -(id + 1)
}
