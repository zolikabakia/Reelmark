package app.reelmark.camera

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** The slate notes stored with each clip (reel, scene, take, interior/day, production names,
 *  good take), the last clip, and whether the slate edits it.
 *
 *  Kept in memory and saved in their own preferences file, so drawing the Media list never
 *  re-reads JSON (#40) and resetting the settings never touches them (#29). Saving is debounced
 *  and done on a background thread, so a burst of changes (deleting many clips, typing notes)
 *  writes the file once and never on the UI thread (#89). Nothing is read in onCreate: the file
 *  is read on first use or by [preload] after the camera is up (#124, #142).
 */
internal object ClipNotes {
    private const val FILE = "reelmark_clips"
    const val K_CLIPS = "clips"
    const val K_LAST = "last_clip"
    const val K_LAST_MODE = "s_last"
    const val K_LAST_TAKE = "last_take"
    /** How long changes are gathered before one save. */
    const val SAVE_DELAY_MS = 400L

    /** The notes themselves: plain Kotlin, no Android, so it can be unit-tested. */
    class Store {
        val map = LinkedHashMap<String, JSONObject>()

        fun parse(json: String?) {
            map.clear()
            if (json.isNullOrEmpty())
                return
            try {
                val all = JSONObject(json)
                for (k in all.keys())
                    all.optJSONObject(k)?.let { map[k] = it }
            } catch (_: Exception) {
                // unreadable notes: start empty rather than fail
            }
        }

        fun serialize(): String {
            val all = JSONObject()
            try {
                for ((k, v) in map) all.put(k, v)
            } catch (_: Exception) {
                // only NaN numbers can fail here
            }
            return all.toString()
        }

        operator fun get(id: String?): JSONObject? = id?.let { map[it] }

        fun isGood(id: String?): Boolean = get(id)?.optBoolean("good") == true

        fun put(id: String, notes: JSONObject) {
            map[id] = notes
        }

        fun set(id: String, field: String, value: Any) {
            try {
                map.getOrPut(id) { JSONObject() }.put(field, value)
            } catch (_: Exception) {
                // see serialize()
            }
        }

        fun remove(id: String) {
            map.remove(id)
        }

        /** Drops the notes of clips not in [existing]; returns how many went. */
        fun retainOnly(existing: Set<String>): Int {
            val before = map.size
            map.keys.retainAll(existing)
            return before - map.size
        }

        fun goodCount(ids: Iterable<String>): Int = ids.count { isGood(it) }
    }

    private val store = Store()
    private var sp: SharedPreferences? = null
    /** The settings file older versions kept the notes in (moved on first load, #29). */
    private var oldFile: SharedPreferences? = null
    private var lastClip: String? = null
    /** Every file of the last take (several when it rolled over, #121); lastClip is its last. */
    private val lastTake = ArrayList<String>()
    private var lastMode = false
    private var saveQueued = false
    private var loaded = true
    /** The saved notes text, until parsed (#124). */
    private var rawClips: String? = null
    private var parsed = true
    /** How many times the notes were serialized / parsed (read by tests, #89, #124). */
    var serializations = 0
        private set
    var parses = 0
        private set
    private val saver = Executors.newSingleThreadScheduledExecutor { r -> Thread(r, "rm-notes").apply { isDaemon = true } }

    fun init(c: Context) {
        synchronized(this) {
            if (sp != null)
                return
        }
        initWith(c.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE), Prefs.sp)
    }

    /** Uses [notes] as the notes file (and [old] for the move from older versions, #29).
     *  Nothing is read here. Separate from init() so it can be unit-tested. */
    @Synchronized
    fun initWith(notes: SharedPreferences, old: SharedPreferences?) {
        sp = notes
        oldFile = old
        loaded = false
        parsed = false
        rawClips = null
        store.map.clear()
        lastClip = null
        lastMode = false
        lastTake.clear()
        saveQueued = false
    }

    /** Reads the notes file (not yet parsing the notes). Called with the lock held. */
    private fun ensureLoaded() {
        if (loaded)
            return
        loaded = true
        val file = sp ?: return
        val old = oldFile
        if (!file.contains(K_CLIPS) && old != null && old.contains(K_CLIPS)) {
            file.edit().putString(K_CLIPS, old.getString(K_CLIPS, "{}"))
                    .putString(K_LAST, old.getString(K_LAST, null))
                    .putBoolean(K_LAST_MODE, old.getBoolean(K_LAST_MODE, false)).apply()
            old.edit().remove(K_CLIPS).remove(K_LAST).remove(K_LAST_MODE).apply()
        }
        rawClips = file.getString(K_CLIPS, "{}")
        lastClip = file.getString(K_LAST, null)
        lastMode = file.getBoolean(K_LAST_MODE, false)
        lastTake.clear()
        try {
            val t = JSONArray(file.getString(K_LAST_TAKE, "[]"))
            for (i in 0 until t.length())
                lastTake.add(t.getString(i))
        } catch (_: Exception) {
            // an older file: the take is just its last clip
        }
        lastClip?.let {
            if (it !in lastTake) {
                lastTake.clear()
                lastTake.add(it)
            }
        }
    }

    /** Parses the notes if not done yet. Called with the lock held. */
    private fun ensureParsed() {
        ensureLoaded()
        if (parsed)
            return
        store.parse(rawClips)
        rawClips = null
        parsed = true
        parses++
    }

    /** Reads and parses the notes now, on the calling (background) thread (#124). The parse
     *  runs outside the lock, so the screen's quick reads (last clip, slate mode) never wait
     *  for it (#142). */
    fun preload() {
        val raw: String?
        synchronized(this) {
            if (sp == null)
                return
            ensureLoaded()
            if (parsed)
                return
            raw = rawClips
        }
        val tmp = Store()
        tmp.parse(raw)
        synchronized(this) {
            if (parsed)
                return   // something needed the notes first and parsed them itself
            store.map.clear()
            store.map.putAll(tmp.map)
            rawClips = null
            parsed = true
            parses++
        }
    }

    /** Asks for a save; changes within [SAVE_DELAY_MS] share it. Called with the lock held. */
    private fun save() {
        if (sp == null || saveQueued)
            return
        saveQueued = true
        saver.schedule({ flush() }, SAVE_DELAY_MS, TimeUnit.MILLISECONDS)
    }

    /** Writes queued changes at once on the background thread (the screen is going away). */
    fun flushSoon() {
        saver.execute { flush() }
    }

    /** Writes any queued changes now (on the calling thread). */
    fun flush() {
        val json: String
        val last: String?
        val take: String
        val mode: Boolean
        val to: SharedPreferences
        synchronized(this) {
            to = sp ?: return
            if (!saveQueued)
                return
            saveQueued = false
            ensureParsed()
            json = store.serialize()
            serializations++
            last = lastClip
            mode = lastMode
            take = JSONArray(lastTake).toString()
        }
        to.edit().putString(K_CLIPS, json).putString(K_LAST, last).putBoolean(K_LAST_MODE, mode)
                .putString(K_LAST_TAKE, take).apply()
    }

    @Synchronized
    fun get(id: String?): JSONObject? {
        ensureParsed()
        return store[id]
    }

    @Synchronized
    fun isGood(id: String?): Boolean {
        ensureParsed()
        return store.isGood(id)
    }

    /** A clip that is a take of its own. */
    fun remember(id: String, notes: JSONObject) = rememberPart(id, notes, true)

    /** One file of a take: [firstOfTake] starts a new take, otherwise the file is the next part
     *  of the current one (a long take that rolled over, #121). It becomes the last clip. */
    @Synchronized
    fun rememberPart(id: String, notes: JSONObject, firstOfTake: Boolean) {
        ensureParsed()
        if (!firstOfTake && id in lastTake && store[id] != null) {
            // already noted as part of this take (a stop after a roll-over that failed reports
            // the part before): keep its notes, marks and edits (#143)
            lastClip = id
            save()
            return
        }
        var n = notes
        if (!firstOfTake) {
            // a later part of a rolling take: the notes as the take's earlier part has them now,
            // so a good mark or 'Last clip' edit made during the take reaches it too (#139)
            store[lastTake.lastOrNull()]?.let { prev ->
                try {
                    n = JSONObject(prev.toString())
                } catch (_: Exception) {
                    // keep the press-time notes
                }
            }
        }
        store.put(id, n)
        if (firstOfTake)
            lastTake.clear()
        if (id !in lastTake)
            lastTake.add(id)
        lastClip = id
        save()
    }

    @Synchronized
    fun set(id: String, field: String, value: Any) {
        ensureParsed()
        store.set(id, field, value)
        save()
    }

    /** Every file of the take [id] belongs to, if it is the last take; else just [id]. */
    @Synchronized
    fun takeOf(id: String?): List<String> {
        ensureLoaded()
        return when {
            id == null -> emptyList()
            id in lastTake -> ArrayList(lastTake)
            else -> listOf(id)
        }
    }

    /** Sets a note on every file of [id]'s take, with one save (#121). */
    @Synchronized
    fun setTake(id: String, field: String, value: Any) {
        ensureParsed()
        for (part in takeOf(id))
            store.set(part, field, value)
        save()
    }

    /** A clip was deleted: its notes go too. */
    fun remove(id: String) = removeAll(listOf(id))

    /** Clips were deleted: their notes go, with one save for all (#89). If the last clip is
     *  among them, the slate goes back to the next clip (#79). */
    @Synchronized
    fun removeAll(ids: Collection<String>) {
        ensureParsed()
        if (ids.isEmpty())
            return
        for (id in ids) {
            store.remove(id)
            lastTake.remove(id)
            if (id == lastClip) {
                lastClip = null
                lastMode = false
            }
        }
        if (lastClip == null)
            lastTake.clear()
        save()
    }

    /** Drops the notes of clips that no longer exist (deleted outside the app, #89). Hash
     *  look-ups, so thousands of clips take milliseconds under the lock (#124). */
    @Synchronized
    fun prune(existing: Collection<String>) {
        ensureParsed()
        val keep = existing as? Set<String> ?: HashSet(existing)
        val lastGone = lastClip?.let { it !in keep } == true
        lastTake.retainAll(keep)
        if (store.retainOnly(keep) > 0 || lastGone) {
            if (lastGone) {
                lastClip = null
                lastMode = false
                lastTake.clear()
            }
            save()
        }
    }

    @Synchronized
    fun lastClip(): String? {
        ensureLoaded()
        return lastClip
    }

    @Synchronized
    fun lastMode(): Boolean {
        ensureLoaded()
        return lastMode && lastClip != null
    }

    @Synchronized
    fun setLastMode(on: Boolean) {
        ensureLoaded()
        lastMode = on
        save()
    }
}
