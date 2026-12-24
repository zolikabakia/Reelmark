package app.reelmark.camera

import app.reelmark.camera.rec.FramePipeline
import app.reelmark.camera.rec.WebmTiming
import app.reelmark.camera.ui.AnalysisRules
import app.reelmark.camera.ui.GlyphTurn
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import kotlin.math.abs

/** 1.1.2: the fixes from the validation of 1.1.1 (#397-#408) and the phone feedback (#410-#414). */
class Release112Test {
    @Before
    fun prefs() = Prefs.useForTests(FakePrefs())

    // ---- #397 a paused WebM take draws nothing ----

    @Test
    fun aHeldTargetDrawsNoFrames() {
        // every frame as it comes
        val plain = FramePipeline.StampRule()
        assertEquals(1_000L, plain.stamp(1_000))
        plain.held = true
        assertEquals(-1L, plain.stamp(2_000))
        plain.held = false
        assertEquals(3_000L, plain.stamp(3_000))
        // a fractional rate
        val paced = FramePipeline.StampRule().apply { setPace(TakeKind.fractionalPace(24, true)) }
        assertTrue(paced.stamp(1_000_000_000) > 0)
        paced.held = true
        assertEquals(-1L, paced.stamp(1_041_666_667))
        assertEquals(-1L, paced.stamp(1_083_333_333))
        paced.held = false
        assertTrue("drawn again after the pause", paced.stamp(3_000_000_000) > 0)
        // a timelapse, as before
        val lapse = FramePipeline.StampRule().apply { setLapse(500_000_000, 24) }
        assertEquals(0L, lapse.stamp(0))
        lapse.held = true
        assertEquals(-1L, lapse.stamp(600_000_000))
    }

    // ---- #398, #399 the WebM sound's timeline ----

    @Test
    fun onlySoundReallyQueuedMovesTheTimeline() {
        val t = WebmTiming.SoundTimeline(48_000, 2)
        assertTrue(t.begin(1_000_000, false, 0))
        assertFalse(t.begin(2_000_000, false, 0))
        t.queued(960 * 2)   // 20 ms
        assertEquals(1_020_000L, t.nextPtsUs())
        t.queued(0)          // the encoder had no room: nothing went in
        assertEquals("a buffer not queued doesn't move the sound early", 1_020_000L, t.nextPtsUs())
        t.queued(480 * 2)   // half went in
        assertEquals(1_030_000L, t.nextPtsUs())
    }

    @Test
    fun aStartOnTheFallbackClockIsCorrected() {
        val t = WebmTiming.SoundTimeline(48_000, 1)
        t.begin(5_000_000, true, 960)   // timed on the fallback clock at frame 960
        assertEquals(0L, t.correctionUs)
        // the microphone's clock: its frame 0 at 4.95 s, so frame 960 (20 ms) was at 4.97 s
        t.anchor(4_950_000_000)
        assertEquals(-30_000L, t.correctionUs)
        // a start already on the microphone's clock is left alone
        val u = WebmTiming.SoundTimeline(48_000, 1)
        u.begin(5_000_000, false, 0)
        u.anchor(4_000_000_000)
        assertEquals(0L, u.correctionUs)
    }

    @Test
    fun aStopBeforeTheSoundsFormatKeepsThePictures() {
        assertEquals(WebmTiming.Start.WAIT, WebmTiming.muxerStart(0, true, -1, 500_000))
        assertEquals(WebmTiming.Start.VIDEO_ONLY, WebmTiming.muxerStart(0, true, -1, 500_000, stopping = true))
        assertEquals(WebmTiming.Start.WAIT, WebmTiming.muxerStart(-1, true, -1, 0, stopping = true))
    }

    // ---- #402 the lens file's share from the press ----

    @Test
    fun theLensShareFollowsThePressTurn() {
        // a 9:16 clip pressed upright (turn 0) from a 4:3 stream: 75 % of the width, all the height
        val upright = TrackRules.pressShare(720, 1280, 1280, 960, 0)
        assertEquals(0.75f, upright.first, 1e-4f)
        assertEquals(1f, upright.second, 1e-4f)
        assertEquals(ClipShape.fieldOfView(720, 1280, 1280, 960, true), upright)
        // a 16:9 clip pressed sideways (turn 90 or 270): the whole width, 75 % of the height
        assertEquals(ClipShape.fieldOfView(1280, 720, 1280, 960, false), TrackRules.pressShare(1280, 720, 1280, 960, 270))
        assertEquals(TrackRules.pressShare(1280, 720, 1280, 960, 90), TrackRules.pressShare(1280, 720, 1280, 960, -90))
    }

    // ---- #403 a burst's RAW + JPEG stays one shot ----

    @Test
    fun uniqueNamesKeepTheirFilesTogether() {
        fun f(id: Long, name: String, mime: String, added: Long) = MediaItems.PhotoFile(id, name, mime, added, 1000, 4000, 3000)
        val newName = MediaItems.group(listOf(f(1, "RM_20261224_101010_123.jpg", "image/jpeg", 100),
                f(2, "RM_20261224_101010_123.dng", "image/x-adobe-dng", 108)))
        assertEquals("the DNG saved 8 s after its JPEG", 1, newName.size)
        val bracket = MediaItems.group(listOf(f(1, "A001_S01_T02_101010_123_EV3.jpg", "image/jpeg", 100),
                f(2, "A001_S01_T02_101010_123_EV3.dng", "image/x-adobe-dng", 120)))
        assertEquals(1, bracket.size)
        val oldName = MediaItems.group(listOf(f(1, "RM_20261223_101010.jpg", "image/jpeg", 100),
                f(2, "RM_20261223_101010.dng", "image/x-adobe-dng", 160)))
        assertEquals("an old name still splits", 2, oldName.size)
        assertFalse("an old burst's index isn't a millisecond", MediaItems.uniqueName("RM_20261223_202026_3"))
        assertTrue(MediaItems.uniqueName("RM_20261224_022631_423_2"))
    }

    // ---- #404 a take's track stays while its clip does ----

    @Test
    fun theTrackGoesOnlyWithItsClip() {
        assertEquals(MediaItems.TrackStep.NOW, MediaItems.trackStep(listOf(MediaItems.Deleted.DELETED)))
        assertEquals(MediaItems.TrackStep.NOW, MediaItems.trackStep(listOf(MediaItems.Deleted.ABSENT)))
        assertEquals(MediaItems.TrackStep.AFTER_CONFIRM, MediaItems.trackStep(listOf(MediaItems.Deleted.ASK)))
        assertEquals("a delete that failed keeps the track", MediaItems.TrackStep.KEEP,
                MediaItems.trackStep(listOf(MediaItems.Deleted.DELETED, MediaItems.Deleted.FAILED)))
    }

    // ---- #405 an updated install is asked for photos ----

    @Test
    fun theMediaRowNeedsPhotosToo() {
        val video = android.Manifest.permission.READ_MEDIA_VIDEO
        val images = android.Manifest.permission.READ_MEDIA_IMAGES
        assertFalse("videos alone (an install from 1.1.0)", OnboardingScreen.rowGranted(2, 33) { it == video })
        assertTrue(OnboardingScreen.rowGranted(2, 34) { it == video || it == images })
        assertTrue(OnboardingScreen.rowGranted(2, 30) { it == android.Manifest.permission.READ_EXTERNAL_STORAGE })
        assertTrue(OnboardingScreen.rowGranted(0, 34) { it == android.Manifest.permission.CAMERA })
    }

    // ---- #406 a mask isn't published across a stop ----

    @Test(timeout = 5000)
    fun aStopCantFallBetweenTheCheckAndTheWrite() {
        val loop = AnalysisRules.Loop()
        val g = loop.start() ?: error("starts")
        var stillRunningWhilePublishing = false
        val published = loop.publish(g) {
            // a stop from another thread now has to wait until the publish is done
            val t = Thread { loop.stop() }.apply { start() }
            Thread.sleep(80)
            stillRunningWhilePublishing = loop.running
            t.join(10)
        }
        assertTrue(published)
        assertTrue("the stop waited for the publish", stillRunningWhilePublishing)
        Thread.sleep(100)
        assertFalse("after the stop nothing is published", loop.publish(g) { error("must not run") })
    }

    // ---- #407 the round buttons never cover the storage card ----

    @Test
    fun theRoundButtonsStayOffTheStorageCard() {
        val d = 2.625f
        for (vwDp in listOf(600f, 520f, 460f)) {
            val vw = vwDp * d
            val sideW = minOf(150 * d, vw * 0.2f)
            val sw = minOf(190 * d, vw * 0.26f)
            val cx = vw / 2
            val gap = (vw - 2 * sideW - sw) / 2 - 18 * d
            val r = ControlRules.barsRoundButtons(0f, sideW, cx, sw, gap, 0f, 40 * d, d)
            val s = r[1]
            val cardL = cx - sw / 2
            val cardR = cx + sw / 2
            val histR = 6 * d + sideW
            for (x in listOf(r[2], r[3])) {
                val overCard = x < cardR && x + s > cardL
                assertFalse("${vwDp}dp: a button at ${x / d}dp over the card ${cardL / d}..${cardR / d}", overCard)
                assertTrue("${vwDp}dp: clear of the histogram", x >= histR)
            }
            assertTrue(s >= 28 * d - 0.01f)
        }
    }

    // ---- #408 the viewer ----

    @Test
    fun theViewersRules() {
        val fm = ViewerRules.frameMs(48, 2000)   // 24 fps
        assertEquals(41.6667, fm, 1e-3)
        assertEquals(1000.0 / 30, ViewerRules.frameMs(0, 0), 1e-9)
        assertEquals(42L, ViewerRules.stepTarget(0, fm, 1, 2000))
        assertEquals(42L, ViewerRules.stepTarget(83, fm, -1, 2000))
        assertEquals(0L, ViewerRules.stepTarget(10, fm, -1, 2000))
        assertEquals("never past the end", 1999L, ViewerRules.stepTarget(1990, fm, 1, 2000))
        assertEquals(500L, ViewerRules.scrubMs(150f, 100f, 300f, 2000))
        assertEquals(0L, ViewerRules.scrubMs(50f, 100f, 300f, 2000))
        assertEquals("00:00:01:12", ViewerRules.timecode(1500, 24.0))
        assertEquals("non-drop timecode counts frames: a minute at 29.97 is 1798 frames", "00:00:59:28", ViewerRules.timecode(60_000, 29.97))
        assertArrayEquals(floatArrayOf(0f, 375f, 1080f, 982.5f), ViewerRules.fit(1080f, 1357.5f, 16f, 9f), 0.5f)
        assertEquals(1 to 0, ViewerRules.pair(listOf("X.dng", "X.jpg"), listOf("image/x-adobe-dng", "image/jpeg")))
        assertEquals(0 to -1, ViewerRules.pair(listOf("X.heic"), listOf("image/heif")))
        assertEquals(-100f, ViewerRules.clampPan(-100f, 2000f, 1000f))
        assertEquals(-1000f, ViewerRules.clampPan(-5000f, 2000f, 1000f))
        assertEquals("a small picture stays centred", 250f, ViewerRules.clampPan(-40f, 500f, 1000f))
        assertNull(ViewerRules.exifMatrix(1))
        assertArrayEquals("a quarter turn clockwise", floatArrayOf(0f, -1f, 1f, 0f), ViewerRules.exifMatrix(6), 0f)
        assertTrue(ViewerRules.slateLines(1, 2, 3, true, false, "", "", "", "", true, "")[0].contains("Reel 1  Scene 2  Take 3  INT NIGHT"))
    }

    // ---- #410 the meter shows the sound now ----

    @Test(timeout = 3000)
    fun theMeterSkipsItsBacklog() {
        // 200 ms quiet waiting behind a blocking read, then one loud block: the newest
        val run = AudioMeter.Run()
        val waiting = 20
        var queue = waiting + 1
        val reported = ArrayList<Float>()
        val reader = object : AudioMeter.Reader {
            override fun read(buf: ShortArray, off: Int, len: Int): Int {
                if (queue <= 0) {
                    run.running = false
                    return 0
                }
                queue--
                buf.fill(if (queue == 0) 16384 else 33, 0, len)   // the oldest quiet block
                return len
            }
            override fun readNow(buf: ShortArray, off: Int, len: Int): Int {
                if (queue <= 0) return 0
                queue--
                buf.fill(if (queue == 0) 16384 else 33, 0, len)   // the last one is loud (-6 dBFS)
                return len
            }
        }
        AudioMeter.loop(reader, 1, false, run) { l, _ -> reported += l }
        assertTrue("reported $reported", reported.isNotEmpty())
        assertTrue("the first level is the newest block's: ${reported[0]}", abs(reported[0] + 6.02f) < 0.2f)
    }

    // ---- #412 no blank band upright with a 16:9 clip ----

    @Test
    fun theSpareHeightIsSpreadOut() {
        // 1080x2400 at 420 dpi: 914 dp tall; the area under the timecode row about 694 dp
        val screen = 914f
        val gap = ControlRules.uprightGap(694f, 231f, 194f, 0f, 70f)
        assertTrue("each gap ${gap} dp", gap < screen * 0.10f)
        assertEquals(0f, ControlRules.uprightGap(400f, 231f, 194f, 0f, 70f), 0f)
        assertTrue("an open panel takes its room from the gaps",
                ControlRules.uprightGap(694f, 231f, 194f, 130f, 70f) < gap)
    }

    // ---- #413 labels turn with the phone ----

    @Test
    fun labelsTurnBackByWhatTheScreenDidntTurn() {
        assertEquals("upright, screen upright", 0f, GlyphTurn.target(0, 0), 0f)
        assertEquals("left side up, screen locked upright", -90f, GlyphTurn.target(90, 0), 0f)
        assertEquals("right side up, screen locked upright", 90f, GlyphTurn.target(270, 0), 0f)
        assertEquals("the screen turned with the phone", 0f, GlyphTurn.target(270, 90), 0f)
        assertEquals(0f, GlyphTurn.target(90, 270), 0f)
        assertEquals("not known yet", 0f, GlyphTurn.target(-1, 0), 0f)
        assertEquals(180f, GlyphTurn.target(180, 0), 0f)
        assertEquals("the short way round", 190f, GlyphTurn.shortest(170f, -170f), 1e-4f)
        assertEquals(-190f, GlyphTurn.shortest(-170f, 170f), 1e-4f)
        assertEquals(-90f, GlyphTurn.shortest(0f, -90f), 1e-4f)
        assertEquals(1f, GlyphTurn.fitScale(60f, 54f, 0f), 1e-5f)
        assertEquals(54f / 60f, GlyphTurn.fitScale(60f, 54f, 90f), 1e-4f)
    }
}
