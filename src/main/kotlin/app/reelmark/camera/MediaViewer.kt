package app.reelmark.camera

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.RectF
import android.graphics.SurfaceTexture
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.net.Uri
import android.os.SystemClock
import android.util.Log
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.Surface
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import app.reelmark.camera.ui.Icons
import java.util.Locale
import java.util.concurrent.Executors

/** Media's own viewer (1.1.2, #408): a take or a photo opens here, offline, in Reelmark's look,
 *  upright or sideways, instead of in whatever app the phone has as its default (on the test
 *  phone that was a photo-backup app showing a black screen).
 *
 *  - A clip: play and pause, a scrub bar, a frame back and forward, sound on or off, the timecode,
 *    and the take's slate data and colour note; its proxy (WebM or MP4, Movies/Reelmark/Proxy) when
 *    it has one. Android's own MediaPlayer plays MP4 (H.264, HEVC, AV1) and WebM (VP9, Opus).
 *  - A photo: the processed picture (JPEG, HEIC, AVIF, ...), pinch and double-tap zoom, and for a
 *    RAW + JPEG shot the RAW beside it.
 *  - "Open in..." hands the file to another app through Android's chooser. */
internal class MediaViewer(private val a: CineActivity, private val onClose: () -> Unit) {
    private val root = Root(a)
    private val video = TextureView(a)
    private val photo = PhotoView(a)
    private var item: MediaScreen.Clip? = null
    private var proxy: Uri? = null
    private var showingProxy = false

    // the clip
    private var player: MediaPlayer? = null
    private var surface: Surface? = null
    /** The clip's playing state, set afresh for every clip opened (#416). */
    private val st = ViewerRules.ClipState()
    private var prepared: Boolean by st::prepared
    private var durationMs: Long by st::durationMs
    private var frameMs: Double by st::frameMs
    private var videoW: Int by st::videoW
    private var videoH: Int by st::videoH
    private var muted = false
    private var scrubbing: Boolean by st::scrubbing
    /** The last position asked for (a seek takes a moment to show in getCurrentPosition). */
    private var wantedMs: Long by st::wantedMs
    private var slate: List<String> = emptyList()

    // the photo
    private var names: List<String> = emptyList()
    private var mimes: List<String> = emptyList()
    private var processedIndex = -1
    private var rawIndex = -1
    private var showingRaw = false
    private var photoNote = ""

    val isOpen get() = root.visibility == View.VISIBLE

    fun view(): View = root

    init {
        root.visibility = View.GONE
        root.setBackgroundColor(0xFF000000.toInt())
        root.addView(video)
        root.addView(photo)
        video.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
            override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) {
                surface = Surface(st)
                startClip()
            }
            override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) = Unit
            override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean {
                if (player != null) wantedMs = positionMs()   // back at the same place (#421)
                releasePlayer()
                surface?.release()
                surface = null
                return true
            }
            override fun onSurfaceTextureUpdated(st: SurfaceTexture) = Unit
        }
        root.contentDescription = "Viewer"
    }

    /** Opens [c]: [proxyUri] is its proxy, if it has one. */
    fun show(c: MediaScreen.Clip, proxyUri: Uri?) {
        close(false)
        // nothing of the last clip carries over: its place, length, frame step, size (#416), nor the
        // last photo's pair (#439)
        st.reset()
        processedIndex = -1
        rawIndex = -1
        item = c
        proxy = proxyUri
        showingProxy = false
        root.visibility = View.VISIBLE
        root.bringToFront()
        if (c.photo) {
            video.visibility = View.GONE
            photo.visibility = View.VISIBLE
            names = emptyList()
            mimes = emptyList()
            showingRaw = false
            photoNote = ""
            loadPhotoInfo(c)
        } else {
            photo.visibility = View.GONE
            photo.set(null)
            video.visibility = View.VISIBLE
            slate = slateOf(c)
            if (video.isAvailable) startClip()
        }
        root.requestLayout()
        root.invalidate()
        root.nodesChanged()
        Log.i(TAG, "viewer: ${if (c.photo) "photo" else "clip"} ${c.name}${if (proxyUri != null) " (has a proxy)" else ""}")
    }

    /** Closes the viewer; true when it was open. */
    fun close(tell: Boolean = true): Boolean {
        if (!isOpen) return false
        releasePlayer()
        photo.set(null)
        root.visibility = View.GONE
        item = null
        if (tell) onClose()
        return true
    }

    /** Debug test hook (#415): what TalkBack is given, read from the viewer's own node provider. */
    fun nodesForTest(): String {
        val p = root.nodes
        val host = p.createAccessibilityNodeInfo(android.view.View.NO_ID) ?: return "no host node"
        val sb = StringBuilder("viewer nodes (${host.childCount}):")
        val r = android.graphics.Rect()
        for (i in 0 until host.childCount) {
            val n = p.createAccessibilityNodeInfo(i) ?: continue
            n.getBoundsInScreen(r)
            val acts = n.actionList.joinToString("+") { a ->
                when (a.id) {
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK -> "click"
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> "fwd"
                    android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> "back"
                    else -> ""
                }
            }.split('+').filter { it.isNotEmpty() }.joinToString("+")
            sb.append("\n  ").append(n.contentDescription).append(" [").append(n.className?.toString()?.substringAfterLast('.')).append(", ")
                    .append(acts).append(", ").append(r.toShortString()).append(if (n.isSelected) ", selected" else "").append("]")
        }
        return sb.toString()
    }

    /** Debug test hook (#416): the clip moved to [fraction] of its length. */
    fun seekForTest(fraction: Float) {
        if (!prepared) return
        val ms = (durationMs * fraction).toLong()
        seek(ms, true)
        Log.i(TAG, "test: moved to $ms ms of $durationMs")
    }

    /** The app went to the background: the player and its decoder are let go, the place kept (#421). */
    fun pause() {
        if (player != null) {
            wantedMs = positionMs()
            releasePlayer()
        }
        root.invalidate()
    }

    /** Back from the background: the clip again, where it was. */
    fun resume() {
        if (isOpen && item?.photo == false && player == null && surface != null) startClip()
    }

    // ---- the clip ----------------------------------------------------------------------------

    private fun currentUri(): Uri? = if (showingProxy) proxy else item?.uri

    private fun startClip() {
        val c = item ?: return
        val s = surface ?: return
        if (c.photo || player != null) return
        val uri = currentUri() ?: return
        val startAt = wantedMs.coerceAtLeast(0)
        prepared = false
        // the clip's frame length and turn, read in the background
        IO.execute {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(a, uri)
                val dur = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                val frames = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_FRAME_COUNT)?.toIntOrNull() ?: 0
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                // a WebM states no frame count: its frame rate, or its first frames' times (#416)
                val fm = if (frames > 1) ViewerRules.frameMs(frames, dur) else frameMsOf(uri)
                Log.i(TAG, "viewer: frame step ${"%.2f".format(Locale.US, fm)} ms (${if (frames > 1) "$frames frames" else "from the file's frame rate or times"})")
                a.ui.post {
                    if (item !== c) return@post   // another clip was opened meanwhile
                    frameMs = fm
                    if (w > 0 && h > 0) {
                        videoW = if (rot % 180 == 90) h else w
                        videoH = if (rot % 180 == 90) w else h
                        root.requestLayout()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "viewer: no details of the clip: $e")
            } finally {
                try { r.release() } catch (_: Exception) { }
            }
        }
        val mp = MediaPlayer()
        player = mp
        try {
            mp.setDataSource(a, uri)
            mp.setSurface(s)
            mp.setOnPreparedListener {
                if (player !== it || item !== c) return@setOnPreparedListener
                prepared = true
                durationMs = it.duration.toLong().coerceAtLeast(0)
                if (it.videoWidth > 0 && it.videoHeight > 0 && videoW == 16 && videoH == 9) {
                    videoW = it.videoWidth
                    videoH = it.videoHeight
                }
                applyVolume()
                it.seekTo(startAt, MediaPlayer.SEEK_CLOSEST)   // the first frame shows, paused
                root.requestLayout()
                root.invalidate()
                Log.i(TAG, "viewer: playing ${uri.lastPathSegment} from $startAt ms (${durationMs} ms, ${it.videoWidth}x${it.videoHeight}, frame ${"%.1f".format(Locale.US, frameMs)} ms)")
            }
            mp.setOnVideoSizeChangedListener { _, w, h ->
                if (w > 0 && h > 0) {
                    videoW = w
                    videoH = h
                    root.requestLayout()
                }
            }
            mp.setOnCompletionListener { root.invalidate() }
            mp.setOnErrorListener { _, what, extra ->
                Log.w(TAG, "viewer: the clip can't be played ($what, $extra)")
                a.showToast("This clip can't be played here: try Open in…")
                true
            }
            mp.prepareAsync()
        } catch (e: Exception) {
            Log.w(TAG, "viewer: the clip can't be opened: $e")
            a.showToast("This clip can't be opened here: try Open in…")
            releasePlayer()
        }
        tick()
    }

    /** Redraws a little later, once: the loop then goes on only while playing or scrubbing (#419). */
    private fun tick() {
        root.removeCallbacks(ticker)
        root.post(ticker)
    }

    /** A clip's frame length from MediaExtractor: KEY_FRAME_RATE, else the first frames' times. */
    private fun frameMsOf(uri: Uri): Double {
        val ex = android.media.MediaExtractor()
        try {
            ex.setDataSource(a, uri, null)
            for (i in 0 until ex.trackCount) {
                val f = ex.getTrackFormat(i)
                if (f.getString(android.media.MediaFormat.KEY_MIME)?.startsWith("video/") != true) continue
                if (f.containsKey(android.media.MediaFormat.KEY_FRAME_RATE)) {
                    val fps = try { f.getInteger(android.media.MediaFormat.KEY_FRAME_RATE).toFloat() } catch (_: Exception) { f.getFloat(android.media.MediaFormat.KEY_FRAME_RATE) }
                    if (fps > 1f) return ViewerRules.frameMsFromRate(fps)
                }
                ex.selectTrack(i)
                val stamps = ArrayList<Long>()
                while (stamps.size < 12 && ex.sampleTime >= 0) {
                    stamps += ex.sampleTime
                    ex.advance()
                }
                return ViewerRules.frameMsFromStamps(stamps.sorted())
            }
        } catch (e: Exception) {
            Log.w(TAG, "viewer: no frame rate from the file: $e")
        } finally {
            try { ex.release() } catch (_: Exception) { }
        }
        return ViewerRules.DEFAULT_FRAME_MS
    }

    private fun releasePlayer() {
        val mp = player ?: return
        player = null
        prepared = false
        try { mp.release() } catch (_: Exception) { }
    }

    private val ticker = object : Runnable {
        override fun run() {
            if (!isOpen || player == null) return
            if (!scrubbing) root.invalidate()
            if (ViewerRules.keepTicking(player?.isPlaying == true, scrubbing)) root.postDelayed(this, 50)
        }
    }

    private fun positionMs(): Long {
        val mp = player ?: return 0
        if (!prepared) return wantedMs.coerceAtLeast(0)
        val p = try { mp.currentPosition.toLong() } catch (_: Exception) { 0L }
        // a seek just asked for shows before the player catches up
        if (wantedMs >= 0 && !mp.isPlaying) return wantedMs
        return p
    }

    private fun togglePlay() {
        val mp = player ?: return
        if (!prepared) return
        if (mp.isPlaying) mp.pause()
        else {
            if (positionMs() >= durationMs - 50) mp.seekTo(0L, MediaPlayer.SEEK_CLOSEST)
            wantedMs = -1
            mp.start()
        }
        root.invalidate()
        root.nodesChanged()
        tick()
    }

    private fun step(dir: Int) {
        val mp = player ?: return
        if (!prepared) return
        if (mp.isPlaying) mp.pause()
        val t = ViewerRules.stepTarget(positionMs(), frameMs, dir, durationMs)
        wantedMs = t
        mp.seekTo(t, MediaPlayer.SEEK_CLOSEST)
        root.invalidate()
    }

    private fun seek(ms: Long, exact: Boolean) {
        val mp = player ?: return
        if (!prepared) return
        wantedMs = ms
        mp.seekTo(ms, if (exact) MediaPlayer.SEEK_CLOSEST else MediaPlayer.SEEK_PREVIOUS_SYNC)
        root.invalidate()
        tick()
    }

    private fun applyVolume() {
        val v = if (muted) 0f else 1f
        try { player?.setVolume(v, v) } catch (_: Exception) { }
    }

    private fun switchProxy() {
        if (proxy == null) return
        wantedMs = positionMs()
        showingProxy = !showingProxy
        releasePlayer()
        startClip()
        root.invalidate()
    }

    private fun slateOf(c: MediaScreen.Clip): List<String> {
        val s = SlateScreen.clipInfo(c.uri.toString()) ?: return emptyList()
        return ViewerRules.slateLines(s.optInt("reel"), s.optInt("scene"), s.optInt("take"), s.optBoolean("int"), s.optBoolean("day"),
                s.optString("project"), s.optString("director"), s.optString("camera"), s.optString("operator"),
                s.optBoolean("good"), SlateScreen.colourNote(s))
    }

    // ---- the photo ---------------------------------------------------------------------------

    private fun loadPhotoInfo(c: MediaScreen.Clip) {
        IO.execute {
            val ns = ArrayList<String>()
            val ms = ArrayList<String>()
            for (u in c.uris) {
                var n = u.lastPathSegment ?: ""
                var m = ""
                try {
                    a.contentResolver.query(u, arrayOf(android.provider.MediaStore.MediaColumns.DISPLAY_NAME,
                            android.provider.MediaStore.MediaColumns.MIME_TYPE), null, null, null)?.use { cur ->
                        if (cur.moveToFirst()) {
                            n = cur.getString(0) ?: n
                            m = cur.getString(1) ?: ""
                        }
                    }
                } catch (_: Exception) {
                }
                ns += n
                ms += m
            }
            a.ui.post {
                if (item !== c) return@post
                names = ns
                mimes = ms
                val (p, r) = ViewerRules.pair(ns, ms)
                processedIndex = p
                rawIndex = r
                showingRaw = p < 0
                root.nodesChanged()   // the JPEG / RAW controls are there now (#430)
                loadPicture()
            }
        }
    }

    private fun loadPicture() {
        val c = item ?: return
        val i = if (showingRaw) rawIndex else processedIndex
        val uri = c.uris.getOrNull(i) ?: return
        val limit = maxOf(2048, maxOf(a.resources.displayMetrics.widthPixels, a.resources.displayMetrics.heightPixels) * 2)
        photoNote = "Loading…"
        root.invalidate()
        IO.execute {
            val bmp: Bitmap? = try {
                val decoded = ImageDecoder.decodeBitmap(ImageDecoder.createSource(a.contentResolver, uri)) { d, info, _ ->
                    // within a byte budget (#420, #446): sRGB picks a colour space, not 8-bit output,
                    // so a 16-bit PNG or 10-bit HEIF still comes out as RGBA_F16, 8 bytes a pixel
                    val budget = ViewerRules.maxDecodePixels(info.mimeType)
                    d.setTargetSampleSize(ViewerRules.sampleSize(info.size.width, info.size.height, limit, budget))
                    d.setTargetColorSpace(android.graphics.ColorSpace.get(android.graphics.ColorSpace.Named.SRGB))
                    d.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                    Log.i(TAG, "viewer: decoding ${info.mimeType} ${info.size.width}x${info.size.height} within $budget pixels (#446)")
                }
                drawableOrNull(decoded)
            } catch (e: Throwable) {
                // OutOfMemoryError included: a picture too big shows a note, never ends the app (#420)
                Log.w(TAG, "viewer: the picture can't be shown: $e")
                null
            }
            // a DNG comes out of the decoder as the sensor saw it: turned here by its orientation tag
            // (JPEG and HEIC are turned by the decoder itself)
            val shown = if (bmp != null && showingRaw) turned(bmp, uri) else bmp
            a.ui.post {
                if (item !== c) return@post
                photo.set(shown)
                root.nodesChanged()   // (#430)
                photoNote = when {
                    bmp != null -> ""
                    showingRaw -> "This phone can't show the RAW (DNG) here: try Open in…"
                    else -> "This picture can't be shown here: try Open in…"
                }
                root.invalidate()
            }
        }
    }

    /** [b] as it can be drawn (#446): its byte count checked before the canvas sees it (a bitmap
     *  over 100 MB throws on the UI thread, outside any catch); a too-big one is turned to 8 bits a
     *  channel if it is wider, then scaled down; null if even that fails. */
    private fun drawableOrNull(b: Bitmap): Bitmap? {
        Log.i(TAG, "viewer: decoded ${b.width}x${b.height} ${b.config}, ${b.byteCount / 1_000_000} MB (#446)")
        if (ViewerRules.drawable(b.byteCount.toLong())) return b
        var c = b
        if (c.config != Bitmap.Config.ARGB_8888) {
            c.copy(Bitmap.Config.ARGB_8888, false)?.let { if (it !== c) { c.recycle(); c = it } }
        }
        val s = ViewerRules.shrinkScale(c.byteCount.toLong())
        if (s < 1.0) {
            val small = Bitmap.createScaledBitmap(c, maxOf(1, (c.width * s).toInt()), maxOf(1, (c.height * s).toInt()), true)
            if (small !== c) c.recycle()
            c = small
        }
        Log.w(TAG, "viewer: the picture was too big to draw; shown as ${c.width}x${c.height} ${c.config} (#446)")
        return if (ViewerRules.drawable(c.byteCount.toLong())) c else null
    }

    /** [b] turned (and mirrored) as the file's EXIF orientation says. The framework's ExifInterface:
     *  its known faults are in Android versions before Reelmark's minimum (11), and the androidx copy
     *  would be a library of its own. */
    @android.annotation.SuppressLint("ExifInterface")
    private fun turned(b: Bitmap, uri: Uri): Bitmap {
        val o = try {
            a.contentResolver.openInputStream(uri)?.use { android.media.ExifInterface(it).getAttributeInt(
                    android.media.ExifInterface.TAG_ORIENTATION, android.media.ExifInterface.ORIENTATION_NORMAL) }
        } catch (e: Exception) {
            null
        } ?: return b
        val m = ViewerRules.exifMatrix(o) ?: return b
        val mx = Matrix().apply { setValues(floatArrayOf(m[0], m[1], 0f, m[2], m[3], 0f, 0f, 0f, 1f)) }
        return try {
            Bitmap.createBitmap(b, 0, 0, b.width, b.height, mx, true)
        } catch (e: OutOfMemoryError) {
            b
        }
    }

    private fun switchRaw(raw: Boolean) {
        if (raw == showingRaw || (raw && rawIndex < 0) || (!raw && processedIndex < 0)) return
        showingRaw = raw
        loadPicture()
    }

    // ---- Open in... --------------------------------------------------------------------------

    private fun openIn() {
        val c = item ?: return
        val (uri, mime) = if (c.photo) {
            val i = if (showingRaw) rawIndex else processedIndex
            (c.uris.getOrNull(i) ?: c.uri) to (mimes.getOrNull(i)?.takeIf { it.isNotEmpty() } ?: "image/*")
        } else (currentUri() ?: c.uri) to (if (showingProxy) "video/*" else c.mime)
        val view = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            // always the chooser: the phone's default player may not be one that plays it (#408)
            a.startActivity(Intent.createChooser(view, "Open in…"))
            Log.i(TAG, "viewer: open in… chooser for ${uri.lastPathSegment}")
        } catch (e: Exception) {
            a.showToast("No other app can open this")
        }
    }

    // ---- the screen ----------------------------------------------------------------------------

    private inner class Root(c: Context) : ViewGroup(c) {
        // TalkBack (#415): one labelled node per control, the scrub bar a seek bar
        private fun controlList(): List<ViewerRules.Control> {
            val it = item ?: return emptyList()
            return ViewerRules.controls(it.photo, proxy != null, processedIndex >= 0, rawIndex >= 0)
        }

        private fun rectOf(k: ViewerRules.Control): RectF = when (k) {
            ViewerRules.Control.BACK -> backR
            ViewerRules.Control.OPEN_IN -> openR
            ViewerRules.Control.PLAY -> playR
            ViewerRules.Control.FRAME_BACK -> prevR
            ViewerRules.Control.FRAME_FORWARD -> nextR
            ViewerRules.Control.SOUND -> muteR
            ViewerRules.Control.PROXY -> proxyR
            ViewerRules.Control.POSITION -> scrubR
            ViewerRules.Control.PROCESSED -> jpegR
            ViewerRules.Control.RAW -> rawR
        }

        private fun processedName(): String = if (processedIndex >= 0)
            MediaItems.formatOf(MediaItems.PhotoFile(0, names.getOrNull(processedIndex) ?: "", mimes.getOrNull(processedIndex) ?: "", 0, 0, 0, 0)) else "picture"

        private fun labelOf(k: ViewerRules.Control): String {
            val fps = 1000.0 / frameMs
            return ViewerRules.label(k, player?.isPlaying == true, muted, showingProxy, showingRaw, processedName(),
                    ViewerRules.timecode(positionMs(), fps), ViewerRules.timecode(durationMs, fps))
        }

        private fun act(k: ViewerRules.Control) {
            when (k) {
                ViewerRules.Control.BACK -> close()
                ViewerRules.Control.OPEN_IN -> openIn()
                ViewerRules.Control.PLAY -> togglePlay()
                ViewerRules.Control.FRAME_BACK -> step(-1)
                ViewerRules.Control.FRAME_FORWARD -> step(1)
                ViewerRules.Control.SOUND -> { muted = !muted; applyVolume(); invalidate() }
                ViewerRules.Control.PROXY -> switchProxy()
                ViewerRules.Control.POSITION -> togglePlay()
                ViewerRules.Control.PROCESSED -> switchRaw(false)
                ViewerRules.Control.RAW -> switchRaw(true)
            }
            nodesChanged()
        }

        val nodes = app.reelmark.camera.ui.ItemNodes(this, object : app.reelmark.camera.ui.ItemNodes.Items {
            override fun count() = controlList().size
            override fun bounds(i: Int, out: android.graphics.Rect) {
                controlList().getOrNull(i)?.let { rectOf(it).roundOut(out) } ?: out.setEmpty()
            }
            override fun label(i: Int) = controlList().getOrNull(i)?.let { labelOf(it) } ?: ""
            override fun selected(i: Int) = when (controlList().getOrNull(i)) {
                ViewerRules.Control.SOUND -> !muted
                ViewerRules.Control.PROXY -> showingProxy
                ViewerRules.Control.RAW -> showingRaw
                ViewerRules.Control.PROCESSED -> !showingRaw
                else -> false
            }
            override fun click(i: Int) {
                controlList().getOrNull(i)?.let { act(it) }
            }
            override fun scrollable(i: Int) = controlList().getOrNull(i) == ViewerRules.Control.POSITION
            override fun scroll(i: Int, forward: Boolean): Boolean {
                if (!prepared || durationMs <= 0) return false
                // a twentieth of the clip a step, at least a second
                val stepMs = maxOf(1000L, durationMs / 20)
                seek((positionMs() + if (forward) stepMs else -stepMs).coerceIn(0L, maxOf(0L, durationMs - 1)), true)
                return true
            }
        })

        override fun getAccessibilityNodeProvider() = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        fun nodesChanged() = nodes.changed()

        private val barBg = Theme.fill(0xCC141312.toInt())
        private val title = Theme.text(17f, Theme.TEXT, Theme.BOLD)
        private val small = Theme.text(13f, Theme.TEXT_DIM, Theme.REG)
        private val info = Theme.text(13f, Theme.TEXT, Theme.REG)
        private val tc = Theme.text(18f, Theme.TEXT, Theme.BOLD)
        private val chip = Theme.text(14f, Theme.TEXT, Theme.BOLD)
        private val chipOn = Theme.text(14f, Theme.ACCENT_INK, Theme.BOLD)
        private val chipBg = Theme.fill(Theme.PANEL_HI)
        private val chipOnBg = Theme.fill(Theme.ACCENT)
        private val icon = Theme.stroke(Theme.TEXT, 1.8f)
        private val accent = Theme.fill(Theme.ACCENT)
        private val track = Theme.fill(Theme.LINE)
        private val r = RectF()
        // hit areas, in this view's pixels
        private val backR = RectF()
        private val openR = RectF()
        private val playR = RectF()
        private val prevR = RectF()
        private val nextR = RectF()
        private val muteR = RectF()
        private val proxyR = RectF()
        private val scrubR = RectF()
        private val jpegR = RectF()
        private val rawR = RectF()
        private val area = RectF()

        private fun d(v: Float) = Theme.dp(v)

        /** The top bar's and the controls' heights; the picture lies between them. */
        private fun topH() = d(56f)
        private fun bottomH() = if (item?.photo == true) d(72f) else d(118f) + slateH()
        private fun slateH() = if (slate.isEmpty()) 0f else d(18f) * slate.size + d(6f)

        override fun onMeasure(w: Int, h: Int) {
            val fw = MeasureSpec.getSize(w)
            val fh = MeasureSpec.getSize(h)
            setMeasuredDimension(fw, fh)
            layoutArea(fw, fh)
            val box = ViewerRules.fit(area.width(), area.height(), videoW.toFloat(), videoH.toFloat())
            video.measure(MeasureSpec.makeMeasureSpec((box[2] - box[0]).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec((box[3] - box[1]).toInt().coerceAtLeast(1), MeasureSpec.EXACTLY))
            photo.measure(MeasureSpec.makeMeasureSpec(fw, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(fh, MeasureSpec.EXACTLY))
        }

        /** Upright the picture lies between the bars; sideways (little height) it uses the whole
         *  screen, the bars translucent over it. */
        private fun layoutArea(w: Int, h: Int) {
            if (w > h) area.set(0f, 0f, w.toFloat(), h.toFloat())
            else area.set(0f, topH(), w.toFloat(), h - bottomH())
        }

        override fun onLayout(changed: Boolean, l: Int, t: Int, rr: Int, b: Int) {
            layoutArea(rr - l, b - t)
            val box = ViewerRules.fit(area.width(), area.height(), videoW.toFloat(), videoH.toFloat())
            video.layout((area.left + box[0]).toInt(), (area.top + box[1]).toInt(), (area.left + box[2]).toInt(), (area.top + box[3]).toInt())
            // the photo uses the whole screen behind the bars, so a zoomed picture can be seen under them
            photo.layout(0, 0, rr - l, b - t)
        }

        override fun dispatchDraw(c: Canvas) {
            super.dispatchDraw(c)
            val it = item ?: return
            val w = width.toFloat()
            val h = height.toFloat()
            // the top bar: back, the file's name and what it is, Open in...
            c.drawRect(0f, 0f, w, topH(), barBg)
            backR.set(0f, 0f, d(56f), topH())
            Icons.draw(c, Icons.BACK, backR.centerX(), backR.centerY(), d(26f), icon)
            val openLabel = "Open in…"
            val ow = chip.measureText(openLabel) + d(24f)
            openR.set(w - ow - d(10f), d(10f), w - d(10f), topH() - d(10f))
            c.drawRoundRect(openR, d(6f), d(6f), chipBg)
            c.drawText(openLabel, openR.left + d(12f), openR.centerY() + d(5f), chip)
            var name = it.name
            val room = openR.left - d(64f)
            while (title.measureText(name) > room && name.length > 4) name = name.dropLast(1)
            c.drawText(name, d(60f), d(26f), title)
            var sub = if (it.photo) photoSub(it) else clipSub(it)
            while (small.measureText(sub) > room && sub.length > 4) sub = sub.dropLast(1)
            c.drawText(sub, d(60f), d(45f), small)
            if (it.photo) drawPhotoBar(c, w, h) else drawClipBar(c, w, h)
        }

        private fun photoSub(c: MediaScreen.Clip): String {
            val dims = if (c.w > 0) "${c.w}x${c.h}  " else ""
            return dims + String.format(Locale.US, "%.1f MB  ", c.size / 1e6) + c.label
        }

        private fun clipSub(c: MediaScreen.Clip): String {
            val dims = if (videoW > 16) "${videoW}x$videoH  " else ""
            val kind = if (showingProxy) "proxy  " else ""
            return dims + kind + String.format(Locale.US, "%.1f MB", c.size / 1e6)
        }

        private fun drawPhotoBar(c: Canvas, w: Float, h: Float) {
            val top = h - bottomH()
            c.drawRect(0f, top, w, h, barBg)
            if (photoNote.isNotEmpty()) c.drawText(photoNote, d(16f), top - d(14f), info)
            // the pair: the processed picture, and the RAW where the shot has one
            jpegR.setEmpty()
            rawR.setEmpty()
            val cy = top + bottomH() / 2
            var x = d(16f)
            if (processedIndex >= 0) {
                val label = MediaItems.formatOf(MediaItems.PhotoFile(0, names.getOrNull(processedIndex) ?: "", mimes.getOrNull(processedIndex) ?: "", 0, 0, 0, 0))
                x = drawChip(c, label, x, cy, !showingRaw, jpegR)
            }
            if (rawIndex >= 0) x = drawChip(c, "RAW", x + d(8f), cy, showingRaw, rawR)
            val hint = if (photo.zoomed()) "Double-tap to fit" else "Pinch or double-tap to zoom"
            c.drawText(hint, maxOf(x + d(16f), w - small.measureText(hint) - d(16f)), cy + d(5f), small)
        }

        private fun drawChip(c: Canvas, label: String, x: Float, cy: Float, on: Boolean, out: RectF): Float {
            val cw = chip.measureText(label) + d(28f)
            out.set(x, cy - d(20f), x + cw, cy + d(20f))
            c.drawRoundRect(out, d(6f), d(6f), if (on) chipOnBg else chipBg)
            c.drawText(label, x + d(14f), cy + d(5f), if (on) chipOn else chip)
            return out.right
        }

        private fun drawClipBar(c: Canvas, w: Float, h: Float) {
            val top = h - bottomH()
            c.drawRect(0f, top, w, h, barBg)
            val pos = positionMs()
            // the scrub bar
            val sy = top + d(22f)
            scrubR.set(d(20f), sy - d(18f), w - d(20f), sy + d(18f))
            r.set(scrubR.left, sy - d(2f), scrubR.right, sy + d(2f))
            c.drawRoundRect(r, d(2f), d(2f), track)
            val fx = scrubR.left + ViewerRules.fraction(pos, durationMs) * scrubR.width()
            r.set(scrubR.left, sy - d(2f), fx, sy + d(2f))
            c.drawRoundRect(r, d(2f), d(2f), accent)
            c.drawCircle(fx, sy, d(8f), accent)
            // the timecode and the length
            val fps = 1000.0 / frameMs
            val now = ViewerRules.timecode(pos, fps)
            val end = ViewerRules.timecode(durationMs, fps)
            val ty = top + d(58f)
            c.drawText(now, d(20f), ty, tc)
            c.drawText("/ $end", d(20f) + tc.measureText(now) + d(8f), ty, small)
            // the buttons: a frame back, play / pause, a frame forward; sound; the proxy
            val by = top + d(88f)
            val cx = w / 2
            val playing = player?.isPlaying == true
            playR.set(cx - d(28f), by - d(28f), cx + d(28f), by + d(28f))
            c.drawCircle(cx, by, d(26f), accent)
            Icons.draw(c, if (playing) Icons.PAUSE else Icons.PLAY, cx, by, d(24f), Theme.stroke(Theme.ACCENT_INK, 2.2f))
            prevR.set(cx - d(100f), by - d(24f), cx - d(44f), by + d(24f))
            nextR.set(cx + d(44f), by - d(24f), cx + d(100f), by + d(24f))
            drawStep(c, prevR, -1)
            drawStep(c, nextR, 1)
            val sound = if (muted) "Sound off" else "Sound on"
            val mw = chip.measureText(sound) + d(24f)
            muteR.set(w - mw - d(16f), by - d(18f), w - d(16f), by + d(18f))
            c.drawRoundRect(muteR, d(6f), d(6f), if (muted) chipBg else chipOnBg)
            c.drawText(sound, muteR.left + d(12f), by + d(5f), if (muted) chip else chipOn)
            proxyR.setEmpty()
            if (proxy != null) {
                val label = "Proxy"
                val pw = chip.measureText(label) + d(24f)
                proxyR.set(d(16f), by - d(18f), d(16f) + pw, by + d(18f))
                c.drawRoundRect(proxyR, d(6f), d(6f), if (showingProxy) chipOnBg else chipBg)
                c.drawText(label, proxyR.left + d(12f), by + d(5f), if (showingProxy) chipOn else chip)
            }
            // the take's slate data
            var y = top + d(126f)
            for (line in slate) {
                var t = line
                while (info.measureText(t) > w - d(40f) && t.length > 4) t = t.dropLast(1)
                c.drawText(t, d(20f), y, info)
                y += d(18f)
            }
        }

        private fun drawStep(c: Canvas, box: RectF, dir: Int) {
            c.drawRoundRect(box, d(8f), d(8f), chipBg)
            Icons.draw(c, if (dir < 0) Icons.LEFT else Icons.RIGHT, box.centerX() - d(6f) * dir, box.centerY(), d(18f), icon)
            // a bar: one frame, not a jump
            val bx = box.centerX() + d(8f) * dir
            c.drawLine(bx, box.centerY() - d(8f), bx, box.centerY() + d(8f), icon)
        }

        private var downOnControl = false

        override fun onInterceptTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_DOWN) downOnControl = onControl(e.x, e.y)
            return downOnControl
        }

        private fun onControl(x: Float, y: Float): Boolean = y < topH() || y > height - bottomH()

        override fun onTouchEvent(e: MotionEvent): Boolean {
            val x = e.x
            val y = e.y
            if (scrubbing || (e.actionMasked == MotionEvent.ACTION_DOWN && item?.photo == false && scrubR.contains(x, y))) {
                when (e.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        scrubbing = true
                        player?.let { if (prepared && it.isPlaying) it.pause() }
                        seek(ViewerRules.scrubMs(x, scrubR.left, scrubR.right, durationMs), false)
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val now = SystemClock.uptimeMillis()
                        if (now - lastScrubSeek > 60) {
                            lastScrubSeek = now
                            seek(ViewerRules.scrubMs(x, scrubR.left, scrubR.right, durationMs), false)
                        } else {
                            wantedMs = ViewerRules.scrubMs(x, scrubR.left, scrubR.right, durationMs)
                            invalidate()
                        }
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        scrubbing = false
                        seek(ViewerRules.scrubMs(x, scrubR.left, scrubR.right, durationMs), true)
                    }
                }
                return true
            }
            if (e.actionMasked != MotionEvent.ACTION_UP) return true
            when {
                backR.contains(x, y) -> close()
                openR.contains(x, y) -> openIn()
                item?.photo == true && jpegR.contains(x, y) -> switchRaw(false)
                item?.photo == true && rawR.contains(x, y) -> switchRaw(true)
                item?.photo == false && playR.contains(x, y) -> togglePlay()
                item?.photo == false && prevR.contains(x, y) -> step(-1)
                item?.photo == false && nextR.contains(x, y) -> step(1)
                item?.photo == false && muteR.contains(x, y) -> { muted = !muted; applyVolume(); invalidate(); nodesChanged() }
                item?.photo == false && proxyR.contains(x, y) -> switchProxy()
                item?.photo == false && y > topH() && y < height - bottomH() -> togglePlay()
            }
            return true
        }

        private var lastScrubSeek = 0L
    }

    /** The photo: fitted, pinch and double-tap zoom, moved with a finger, never past its edges. */
    private inner class PhotoView(c: Context) : View(c) {
        private var bmp: Bitmap? = null
        private val m = Matrix()
        private val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG)
        private var scale = 1f
        private var fitScale = 1f
        private var tx = 0f
        private var ty = 0f

        fun set(b: Bitmap?) {
            bmp = b
            fitNow()
            invalidate()
        }

        fun zoomed() = scale > fitScale * 1.01f

        private fun fitNow() {
            val b = bmp ?: return
            if (width == 0) return
            fitScale = minOf(width / b.width.toFloat(), height / b.height.toFloat())
            scale = fitScale
            tx = (width - b.width * scale) / 2
            ty = (height - b.height * scale) / 2
        }

        override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = fitNow()

        private fun clamp() {
            val b = bmp ?: return
            scale = ViewerRules.clampZoom(scale, fitScale)
            tx = ViewerRules.clampPan(tx, b.width * scale, width.toFloat())
            ty = ViewerRules.clampPan(ty, b.height * scale, height.toFloat())
        }

        private fun zoomAt(f: Float, fx: Float, fy: Float) {
            val old = scale
            scale = ViewerRules.clampZoom(scale * f, fitScale)
            val k = scale / old
            tx = fx - (fx - tx) * k
            ty = fy - (fy - ty) * k
            clamp()
            invalidate()
            this@MediaViewer.root.invalidate()
        }

        private val scaler = ScaleGestureDetector(c, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                zoomAt(d.scaleFactor, d.focusX, d.focusY)
                return true
            }
        })

        private val gestures = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
            override fun onDown(e: MotionEvent) = true
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                tx -= dx
                ty -= dy
                clamp()
                invalidate()
                return true
            }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                if (zoomed()) {
                    fitNow()
                    invalidate()
                    this@MediaViewer.root.invalidate()
                } else zoomAt(2.5f, e.x, e.y)
                return true
            }
        })

        override fun onTouchEvent(e: MotionEvent): Boolean {
            scaler.onTouchEvent(e)
            gestures.onTouchEvent(e)
            return true
        }

        override fun onDraw(c: Canvas) {
            val b = bmp ?: return
            m.setScale(scale, scale)
            m.postTranslate(tx, ty)
            c.drawBitmap(b, m, paint)
        }
    }

    companion object {
        private const val TAG = "MediaViewer"
        private val IO = Executors.newSingleThreadExecutor { r -> Thread(r, "rm-viewer").apply { isDaemon = true } }
    }
}
