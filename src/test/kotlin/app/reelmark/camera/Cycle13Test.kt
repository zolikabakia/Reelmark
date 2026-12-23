package app.reelmark.camera

import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.rec.Formats
import app.reelmark.camera.ui.Hud
import app.reelmark.camera.ui.ItemNodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** Review cycle 13: what TalkBack reads in Media, Settings and the readouts (#250, #253, #255), no
 *  node for the record button's gap (#257), the lens to open (#251, #254), the time left as the
 *  guard counts it (#252), proxy bytes still to be written (#256). */
class Cycle13Test {
    @Test
    fun mediaTilesAreNamed() {   // #250
        assertEquals("RM_20261223_101500, 0:02, R1 S1 T3 INT DAY, good take, selected",
                MediaScreen.tileDescription("RM_20261223_101500.mp4", "0:02", "R1 S1 T3  INT DAY", good = true, selected = true))
        // outside select mode, no slate notes
        assertEquals("RM_x, 1:05", MediaScreen.tileDescription("RM_x.mp4", "1:05", "", good = false, selected = null))
        assertEquals("RM_x, 1:05, not selected", MediaScreen.tileDescription("RM_x.mp4", "1:05", " ", good = false, selected = false))
    }

    @Test
    fun settingsRowsSayTheirValueOrState() {   // #253
        assertEquals("Also record a small proxy copy, off", SettingsScreen.rowDescription("Also record a small proxy copy", null, toggle = true, on = false))
        assertEquals("Also record a small proxy copy, on", SettingsScreen.rowDescription("Also record a small proxy copy", null, toggle = true, on = true))
        assertEquals("Codec, H.264 (AVC)", SettingsScreen.rowDescription("Codec", "H.264 (AVC)", toggle = false, on = false))
        assertEquals("Open-source licences", SettingsScreen.rowDescription("Open-source licences", null, toggle = false, on = false))
    }

    @Test
    fun readoutsAreSpokenAsTheRulersAreNamed() {   // #255
        assertEquals("White balance", Hud.ReadoutStrip.spokenName("WB"))
        assertEquals("ISO", Hud.ReadoutStrip.spokenName("ISO"))
        assertEquals("Frame rate", Hud.ReadoutStrip.spokenName("FPS"))
        assertEquals("Shutter", Hud.ReadoutStrip.spokenName("SHUTTER"))
    }

    @Test
    fun theRecordButtonsGapGetsNoNode() {   // #257
        // the landscape tool rail: eight tools and the record button's gap (no icon, no name)
        val icons = intArrayOf(5, 4, 3, 7, 0, 8, 2, 1, 6)
        val names = arrayOf("Monitoring tools", "Focus", "Exposure", "LUT", "", "Still", "Stabilisation", "Zoom", "Slate")
        val ids = ItemNodes.presentIds(icons.size) { Hud.IconBar.isItem(icons[it], names[it]) }
        assertEquals(8, ids.size)
        assertFalse(4 in ids)
    }

    private fun lens(index: Int, physical: String?, mm: Int, role: String, front: Boolean = false) = LensCatalog.Lens().apply {
        cameraIndex = index
        physicalId = physical
        equivMm = mm
        this.role = role
        this.front = front
    }

    @Test
    fun theLensToOpen() {   // #251, #254
        val uw = lens(0, "2", 13, "UW")
        val w = lens(0, "3", 24, "W")
        val t = lens(0, "4", 77, "T")
        val f = lens(1, null, 25, "", front = true)
        val all = listOf(uw, w, t, f)
        // the stored lens when it is there: kept after a Reset (#251)
        assertSame(t, LensCatalog.toOpen(all, 0, "4"))
        assertSame(f, LensCatalog.toOpen(all, 1, ""))
        // a stored lens that can't be found: the main lens, not the widest (#254)
        assertSame(w, LensCatalog.toOpen(all, 0, "missing"))
        assertSame(w, LensCatalog.toOpen(all, 5, null))
        // the logical camera stored without a physical lens: its main lens
        assertSame(w, LensCatalog.toOpen(all, 0, null))
        // nothing stored (a fresh install): the main back lens (#240)
        assertSame(w, LensCatalog.toOpen(all, -1, null))
    }

    @Test
    fun theTimeLeftEndsWhereTheGuardStops() {   // #252
        val mb = 1_000_000L
        // 700 MB free, 470 MB of proxy pieces, 50 Mbit/s with a proxy: about 3 s, not minutes
        val usable = ClipRecorder.usableBytes(700 * mb, 470 * mb)
        assertEquals(30 * mb, usable)
        assertEquals(3L, Formats.secondsLeft(usable, 50_000_000, 0, true))
        // nothing left below the reserve
        assertEquals(0L, ClipRecorder.usableBytes(150 * mb, 0))
    }

    @Test
    fun proxyBytesStillToBeWrittenCount() {   // #256
        val mb = 1_000_000L
        // the last take's 470 MB still to be written, nothing recorded yet, 400 MB free: full
        assertTrue(ClipRecorder.storageFull(400 * mb, ClipRecorder.pendingProxyBytes(queued = 470 * mb, current = 0)))
        assertFalse(ClipRecorder.storageFull(800 * mb, ClipRecorder.pendingProxyBytes(queued = 470 * mb, current = 0)))
        assertEquals(500 * mb, ClipRecorder.pendingProxyBytes(queued = 470 * mb, current = 30 * mb))
    }
}
