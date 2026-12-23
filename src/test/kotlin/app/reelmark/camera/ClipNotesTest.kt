package app.reelmark.camera

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** #40: notes are read from memory (no JSON parse per lookup); #29/#42: kept, and removed per clip. */
class ClipNotesTest {
    private fun id(i: Int) = "content://media/external/video/media/$i"

    private fun notes(id: String) = requireNotNull(ClipNotes.get(id)) { "no notes for $id" }

    @Test
    fun isGoodOver1000ClipsIsFast() {
        val s = ClipNotes.Store()
        val ids = (0 until 1000).map { id(it) }
        ids.forEachIndexed { i, id -> s.put(id, JSONObject().put("reel", 1).put("scene", i).put("good", i % 3 == 0)) }
        val t0 = System.nanoTime()
        var good = 0
        repeat(100) { good = s.goodCount(ids) }   // 100 sidebar redraws
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertEquals(334, good)
        assertTrue("100 x 1000 lookups took $ms ms", ms < 500)
    }

    @Test
    fun serializeAndParseKeepEverything() {
        val a = ClipNotes.Store()
        a.put("x", JSONObject().put("reel", 3).put("director", "Ann").put("good", true))
        a.set("y", "scene", 7)
        val b = ClipNotes.Store()
        b.parse(a.serialize())
        assertTrue(b.isGood("x"))
        assertEquals("Ann", b["x"]?.optString("director"))
        assertEquals(7, b["y"]?.optInt("scene"))
    }

    @Test
    fun removeDropsTheNotes() {
        val s = ClipNotes.Store()
        s.put("x", JSONObject().put("good", true))
        s.remove("x")
        assertNull(s["x"])
        assertFalse(s.isGood("x"))
    }

    @Test
    fun unreadableTextStartsEmpty() {
        val s = ClipNotes.Store()
        s.parse("{not json")
        assertTrue(s.map.isEmpty())
    }

    /** #29 (and the migration, #94): notes an older version kept in the settings file move to
     *  their own file, and resetting the settings afterwards leaves them alone. Fails if the
     *  notes stay in (or are read back from) the settings file. */
    @Test
    fun notesMoveOutOfTheSettingsAndSurviveAReset() {
        val settings = FakePrefs()
        val notes = FakePrefs()
        Prefs.useForTests(settings)
        settings.edit().putString("clips", "{\"u1\":{\"good\":true,\"scene\":4}}")
                .putString("last_clip", "u1").putBoolean("s_last", true).apply()
        ClipNotes.initWith(notes, settings)
        assertTrue(ClipNotes.isGood("u1"))
        assertEquals("u1", ClipNotes.lastClip())
        assertTrue(ClipNotes.lastMode())
        assertFalse("moved out of the settings", settings.contains("clips"))
        assertFalse(settings.contains("s_last"))
        Prefs.reset()
        ClipNotes.flush()
        ClipNotes.initWith(notes, settings)   // as at the next start
        assertTrue("kept after Reset", ClipNotes.isGood("u1"))
        assertEquals(4, notes("u1").optInt("scene"))
        assertEquals("u1", ClipNotes.lastClip())
    }

    /** #89: deleting 50 clips serializes the notes once, not 50 times, and not on the caller's
     *  thread until flushed. */
    @Test
    fun removingManyClipsSavesOnce() {
        val file = FakePrefs()
        ClipNotes.initWith(file, null)
        for (i in 0 until 100)
            ClipNotes.remember(id(i), JSONObject().put("scene", i))
        val ids = (0 until 50).map { id(it) }
        ClipNotes.flush()
        val before = ClipNotes.serializations
        ClipNotes.removeAll(ids)
        assertEquals("nothing written yet (debounced, in the background)", before, ClipNotes.serializations)
        ClipNotes.flush()
        assertEquals(before + 1, ClipNotes.serializations)
        ClipNotes.initWith(file, null)
        assertNull(ClipNotes.get(ids[0]))
        assertEquals(99, notes(id(99)).optInt("scene"))
    }

    /** #79: deleting the last clip turns "Slate for: Last clip" off. */
    @Test
    fun removingTheLastClipEndsLastMode() {
        ClipNotes.initWith(FakePrefs(), null)
        ClipNotes.remember("a", JSONObject())
        ClipNotes.setLastMode(true)
        assertTrue(ClipNotes.lastMode())
        ClipNotes.remove("a")
        assertFalse(ClipNotes.lastMode())
        ClipNotes.remember("b", JSONObject())
        assertFalse("stays off for the next clip", ClipNotes.lastMode())
    }

    /** #124: loading the notes file (onCreate) doesn't parse it; the first use or preload() does,
     *  once; and pruning 2000 notes against 2000 clips takes milliseconds (hash lookups). */
    @Test
    fun notesAreParsedLazilyAndPrunedFast() {
        val file = FakePrefs()
        ClipNotes.initWith(file, null)
        val ids = (0 until 2000).map { id(it) }
        ids.forEachIndexed { i, id -> ClipNotes.remember(id, JSONObject().put("scene", i)) }
        ClipNotes.flush()
        val before = ClipNotes.parses
        ClipNotes.initWith(file, null)
        assertEquals("not parsed when loaded", before, ClipNotes.parses)
        ClipNotes.preload()
        assertEquals("parsed once", before + 1, ClipNotes.parses)
        assertEquals(7, notes(ids[7]).optInt("scene"))
        assertEquals(before + 1, ClipNotes.parses)
        // a list, as MediaScreen passes it, that counts look-ups: pruning must copy it into a
        // hash set first and never search the list itself (#124, #142); a timing assert could
        // not tell the two apart
        var lookups = 0
        val counting = object : ArrayList<String>(ids) {
            override fun contains(element: String): Boolean {
                lookups++
                return super.contains(element)
            }
        }
        ClipNotes.prune(counting)
        assertEquals("no list searches", 0, lookups)
        assertEquals(7, notes(ids[7]).optInt("scene"))
    }

    /** #142: loading the notes reads nothing from the file in onCreate: the file is read on
     *  first use (or by the background preload). */
    @Test
    fun nothingIsReadAtInit() {
        var reads = 0
        val file = object : FakePrefs() {
            override fun getString(k: String, d: String?): String? {
                reads++
                return super.getString(k, d)
            }
        }
        ClipNotes.initWith(file, null)
        assertEquals("nothing read in onCreate", 0, reads)
        ClipNotes.lastClip()
        assertTrue("read on first use", reads > 0)
    }

    /** #89: notes of clips that no longer exist are pruned. */
    @Test
    fun pruneDropsNotesOfMissingClips() {
        ClipNotes.initWith(FakePrefs(), null)
        ClipNotes.remember("a", JSONObject().put("good", true))
        ClipNotes.remember("b", JSONObject().put("good", true))
        ClipNotes.prune(listOf("b"))
        assertNull(ClipNotes.get("a"))
        assertTrue(ClipNotes.isGood("b"))
    }

    /** #79: nothing reads the slate's "last clip" mode from the settings file any more (the
     *  migration deleted it there). Reelmark's own code, in Kotlin since the conversion. */
    @Test
    fun nothingReadsLastModeFromTheSettings() {
        val src = File("src/main/kotlin")
        assertTrue("source folder found", src.isDirectory)
        src.walk().filter { it.extension == "kt" }.forEach {
            assertFalse("$it reads s_last from Prefs", it.readText().contains("Prefs.sp.getBoolean(\"s_last\""))
        }
    }
}
