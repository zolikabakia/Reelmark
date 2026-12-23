package app.reelmark.camera

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The slate's notes per clip: press-time snapshot (#106), takes that rolled over (#121), and
 *  'Last clip' mode editing the clip, not the next one (#18, #51). */
class SlateNotesTest {
    @Before
    fun fresh() {
        Prefs.useForTests(FakePrefs())
        ClipNotes.initWith(FakePrefs(), null)
    }

    private fun notes(id: String) = requireNotNull(ClipNotes.get(id)) { "no notes for $id" }

    private fun lastClip() = requireNotNull(ClipNotes.lastClip())

    /** Notes [ids] as the files of one take, slate [press]. */
    private fun take(press: org.json.JSONObject, vararg ids: String) =
            ids.forEachIndexed { i, id -> SlateScreen.rememberClip(id, press, i == 0) }

    /** #106: every part of a rolled-over take is noted with the take number and slate of the
     *  press, even when the slate is changed while recording. Fails with the old rememberClip
     *  (S_TAKE - 1 read at each part's save). */
    @Test
    fun everyPartGetsThePressTimeSlate() {
        Prefs.put(Prefs.S_TAKE, 5)
        Prefs.put(Prefs.S_SCENE, 12)
        val press = SlateScreen.snapshot()
        Prefs.put(Prefs.S_SCENE, 13)          // dialled in during the take
        take(press, "p1", "p2", "p3")
        for (p in listOf("p1", "p2", "p3")) {
            assertEquals(p, 5, notes(p).optInt("take"))
            assertEquals(p, 12, notes(p).optInt("scene"))
        }
    }

    /** #121: the slate's good mark reaches every part of the last take. */
    @Test
    fun goodMarksTheWholeTake() {
        val press = SlateScreen.snapshot()
        take(press, "earlier")
        take(press, "p1", "p2", "p3")
        SlateScreen.setGood(lastClip(), true)
        assertTrue(ClipNotes.isGood("p1"))
        assertTrue(ClipNotes.isGood("p2"))
        assertTrue(ClipNotes.isGood("p3"))
        assertFalse("another take is not touched", ClipNotes.isGood("earlier"))
    }

    /** #18: in 'Last clip' mode a change of scene goes to the clip just shot (all its parts) and
     *  leaves the next clip's scene alone. */
    @Test
    fun lastClipModeEditsTheClipNotTheNextOne() {
        Prefs.put(Prefs.S_SCENE, 3)
        take(SlateScreen.snapshot(), "p1", "p2")
        ClipNotes.setLastMode(true)
        SlateScreen.setNum(Prefs.S_SCENE, 8)
        assertEquals(8, notes("p1").optInt("scene"))
        assertEquals(8, notes("p2").optInt("scene"))
        assertEquals("next clip unchanged", 3, Prefs.integer(Prefs.S_SCENE))
        assertEquals("the slate shows the clip's value", 8, SlateScreen.num(Prefs.S_SCENE))
    }

    /** #51: page 2's text fields (director here) are routed the same way. */
    @Test
    fun lastClipModeRoutesPageTwo() {
        Prefs.put(Prefs.S_DIRECTOR, "Ann")
        take(SlateScreen.snapshot(), "c")
        ClipNotes.setLastMode(true)
        SlateScreen.setText(Prefs.S_DIRECTOR, "Bo")
        assertEquals("Bo", notes("c").optString("director"))
        assertEquals("Ann", Prefs.str(Prefs.S_DIRECTOR))
        assertEquals("Bo", SlateScreen.text(Prefs.S_DIRECTOR))
        // with Last clip off, the next clip is edited
        ClipNotes.setLastMode(false)
        SlateScreen.setText(Prefs.S_DIRECTOR, "Cy")
        assertEquals("Cy", Prefs.str(Prefs.S_DIRECTOR))
        assertEquals("Bo", notes("c").optString("director"))
    }

    /** #139: a good mark made during a rolling take reaches the parts saved after it. */
    @Test
    fun markDuringTheTakeReachesLaterParts() {
        val press = SlateScreen.snapshot()
        SlateScreen.rememberClip("p1", press, true)
        SlateScreen.setGood(lastClip(), true)   // marked while still recording
        SlateScreen.rememberClip("p2", press, false)
        assertTrue(ClipNotes.isGood("p2"))
    }

    /** #143: the part before a failed last part is reported again at the stop: its notes, with
     *  the good mark, are kept, not replaced by a fresh snapshot. */
    @Test
    fun reportedAgainKeepsItsNotes() {
        val press = SlateScreen.snapshot()
        take(press, "p1", "p2")
        SlateScreen.setGood("p2", true)
        SlateScreen.rememberClip("p2", press, false)      // onStopped with the previous part
        assertTrue(ClipNotes.isGood("p2"))
        assertTrue(ClipNotes.isGood("p1"))
    }

    /** The take's parts survive a restart. */
    @Test
    fun lastTakeIsSaved() {
        val file = FakePrefs()
        ClipNotes.initWith(file, null)
        take(SlateScreen.snapshot(), "p1", "p2")
        ClipNotes.flush()
        ClipNotes.initWith(file, null)
        assertEquals(listOf("p1", "p2"), ClipNotes.takeOf("p2"))
    }
}
