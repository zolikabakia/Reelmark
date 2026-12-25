package app.reelmark.camera

import android.app.Activity
import android.app.AlertDialog
import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.util.Size
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.MimeTypeMap
import android.widget.BaseAdapter
import android.widget.GridView
import app.reelmark.camera.rec.ClipRecorder
import app.reelmark.camera.ui.Icons
import app.reelmark.camera.ui.ItemNodes
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** The Media tab: Reelmark's clips (Movies/Reelmark) and photos (Pictures/Reelmark, 1.1.0, #302),
 *  newest first, as a grid of thumbnails. Header: sidebar toggle, title, import, select and sort.
 *  In select mode: share and delete. A photo is one shot (MediaItems): its RAW + JPEG pair is one
 *  tile, opened, shared and deleted together.
 */
internal class MediaScreen(private val a: CineActivity) {
    /** One tile: a clip, or a photo shot ([photo]) with all its files ([uris]) and what they hold
     *  ([label]); [id] is unique across both (MediaItems.photoKey). */
    class Clip(val id: Long, val uri: Uri, val name: String, val durationMs: Long, val added: Long,
               val size: Long, val w: Int, val h: Int, val photo: Boolean = false, val uris: List<Uri> = listOf(uri),
               val label: String = "", val mime: String = "video/*")

    private val header = Header(a)
    private val grid = GridView(a).apply { contentDescription = "Clips and photos" }   // named for TalkBack (#250)
    private val sidebar = Sidebar(a)
    private val frame = Frame(a)
    /** The viewer a tap opens (#408). */
    private val viewer = MediaViewer(a) {
        hiddenForViewer(false)
        refreshViews()
        SettingsScreen.applyOrientationLock(a)   // back to Media's own orientation (#503)
    }

    /** A clip or photo is open in the viewer (1.3.0, #503). */
    fun viewerOpen(): Boolean = viewer.isOpen

    /** While the viewer is open TalkBack reads only it, not the grid behind it (#415). */
    private fun hiddenForViewer(h: Boolean) {
        val mode = if (h) View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS else View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        header.importantForAccessibility = mode
        grid.importantForAccessibility = mode
        sidebar.importantForAccessibility = mode
    }

    private fun showViewer(c: Clip, p: Uri?) {
        hiddenForViewer(true)
        viewer.show(c, p)
        SettingsScreen.applyOrientationLock(a)   // the viewer follows the phone (#503)
    }
    private val all = ArrayList<Clip>()
    private val shown = ArrayList<Clip>()
    private val selected = HashSet<Long>()
    private var selecting = false
    private var sidebarOpen = false
    private var goodOnly = false
    /** All, clips or photos (#302). */
    private var filter = MediaItems.Filter.ALL
    private var landscape = false
    private var sort = 0   // 0 newest, 1 oldest, 2 name
    private val thumbs = object : LruCache<Long, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: Long, value: Bitmap) = value.byteCount
    }
    private val adapter = Adapter()
    /** Thumbnails being loaded, and those that could not be made (not retried until the list
     *  is reloaded), so a tile asks once however often it is drawn (#41). */
    private val loading = HashSet<Long>()
    private val failed = HashSet<Long>()
    /** How many thumbnails were requested (the self-test's "media" step reads it, #92). */
    var thumbnailLoads = 0
        private set

    init {
        frame.setBackgroundColor(Theme.BG)
        grid.adapter = adapter
        grid.verticalSpacing = Theme.dpi(8f)
        grid.horizontalSpacing = Theme.dpi(8f)
        grid.setPadding(Theme.dpi(10f), Theme.dpi(10f), Theme.dpi(10f), Theme.dpi(10f))
        grid.clipToPadding = false
        grid.stretchMode = GridView.STRETCH_COLUMN_WIDTH
        grid.selector = ColorDrawable(0)
        grid.setOnItemClickListener { _, _, pos, _ -> onTap(shown[pos]) }
        grid.setOnItemLongClickListener { _, _, pos, _ ->
            selecting = true
            selected.add(shown[pos].id)
            refreshViews()
            true
        }
        frame.addView(header)
        frame.addView(grid)
        frame.addView(sidebar)
        sidebar.visibility = View.GONE
        frame.addView(viewer.view())
    }

    /** Closes the viewer (back); true when it was open. */
    fun closeViewer(): Boolean = viewer.close()

    /** The app went to the background: a playing clip stops. */
    fun pauseViewer() = viewer.pause()

    /** Back from the background: the clip in the viewer again (#421). */
    fun resumeViewer() = viewer.resume()

    /** Opens [c] in the viewer, with its proxy when it has one (looked up off the UI thread). */
    /** The latest tap (#439): an earlier one's late lookup never opens the viewer. */
    private var openToken = 0

    private fun openViewer(c: Clip) {
        val token = ++openToken
        if (c.photo) {
            showViewer(c, null)
            return
        }
        // on its own thread, not behind the thumbnails (#439)
        OPEN.execute {
            val p = proxiesOf(a.contentResolver, c.name).firstOrNull()
            a.ui.post {
                // only if Media is still shown and this is still the latest tap
                if (token == openToken && a.tabNow() == CineActivity.TAB_MEDIA) showViewer(c, p)
                else Log.i(TAG, "viewer not opened: the tap was overtaken or Media left (#439)")
            }
        }
    }

    /** Debug test hook (media_view, #408): the newest clip, WebM clip, clip with a proxy, photo or
     *  RAW + JPEG shot opens in the viewer (clip | webm | proxy | photo | pair); with [proxy] the
     *  proxy is shown. */
    fun viewForTest(kind: String, tries: Int = 20) {
        if (all.isEmpty()) {
            if (tries > 0) a.ui.postDelayed({ viewForTest(kind, tries - 1) }, 500)
            return
        }
        // a tap overtaken (#439): Media left at once (tap_leave), or a second clip tapped at once
        // (tap_twice): no viewer, or only the second clip's
        if (kind == "tap_leave" || kind == "tap_twice") {
            val clips = all.filter { !it.photo }.sortedByDescending { it.added }
            val c = clips.firstOrNull() ?: return
            Log.i(TAG, "test: $kind with ${c.name} (#439)")
            if (kind == "tap_twice" && clips.size > 1) {
                openViewer(clips[1])
                openViewer(c)
            } else {
                openViewer(c)
                a.showTab(CineActivity.TAB_CAMERA)
            }
            return
        }
        // two kinds (#416): the first opened and moved to 70 %, then the second opened in its place
        if (',' in kind) {
            val (k1, k2) = kind.split(',', limit = 2)
            viewForTest(k1)
            a.ui.postDelayed({ viewer.seekForTest(0.7f) }, 3000)
            a.ui.postDelayed({ viewForTest(k2) }, 5000)
            return
        }
        IO.execute {
            val byNew = all.sortedByDescending { it.added }
            val c = when (kind) {
                "photo" -> byNew.firstOrNull { it.photo }
                // the newest photo whose name holds the text after 'photo:' (the #446 pictures)
                in Regex("photo:.+").let { r -> if (r.matches(kind)) listOf(kind) else emptyList() } ->
                    byNew.firstOrNull { it.photo && it.name.contains(kind.removePrefix("photo:"), true) }
                "pair" -> byNew.firstOrNull { it.photo && it.uris.size > 1 }
                "webm" -> byNew.firstOrNull { !it.photo && it.name.endsWith(".webm", true) }
                "proxy" -> byNew.firstOrNull { !it.photo && proxiesOf(a.contentResolver, it.name).isNotEmpty() }
                else -> byNew.firstOrNull { !it.photo && it.name.endsWith(".mp4", true) }
            }
            val p = if (c != null && !c.photo) proxiesOf(a.contentResolver, c.name).firstOrNull() else null
            a.ui.post {
                if (c == null) Log.w(TAG, "test: no $kind to view")
                else {
                    Log.i(TAG, "test: viewing the newest $kind ${c.name} (#408)")
                    showViewer(c, p)
                    // what TalkBack gets (#415): the viewer's nodes, and the grid behind hidden
                    a.ui.postDelayed({
                        Log.i(TAG, viewer.nodesForTest())
                        Log.i(TAG, "grid hidden from TalkBack: ${grid.importantForAccessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS}")
                    }, 2500)
                }
            }
        }
    }

    fun view(): View = frame

    fun setLandscape(l: Boolean) {
        landscape = l
        frame.requestLayout()
    }

    // ------------------------------------------------------------------------------------------

    fun reload() {
        IO.execute {
            val list = query(a.contentResolver)
            val photos = queryPhotos(a.contentResolver)   // beside the clips (#302)
            if (list != null && !pruned) {
                // once per run: notes of clips deleted outside the app go (#89); the last clip
                // is kept, it may have been saved while this query ran
                pruned = true
                val ids = list.mapTo(ArrayList()) { it.uri.toString() }
                ClipNotes.lastClip()?.let { ids.add(it) }
                ClipNotes.prune(ids)
            }
            a.ui.post {
                all.clear()
                list?.let { all.addAll(it) }
                all.addAll(photos)
                Log.i(TAG, "media: ${list?.size ?: 0} clips, ${photos.size} photos (${photos.sumOf { it.uris.size }} files)")
                failed.clear()   // a fresh list: thumbnails that failed before get one more try
                applyFilter()
            }
        }
    }

    private fun isGood(c: Clip) = !c.photo && ClipNotes.isGood(c.uri.toString())   // in memory: no JSON parsing per draw (#40)

    private fun applyFilter() {
        shown.clear()
        all.filterTo(shown) { MediaItems.shows(filter, goodOnly, it.photo, isGood(it)) }
        when (sort) {
            1 -> shown.sortBy { it.added }
            2 -> shown.sortWith { x, y -> x.name.compareTo(y.name, ignoreCase = true) }
            else -> shown.sortByDescending { it.added }
        }
        refreshViews()
    }

    private fun refreshViews() {
        adapter.notifyDataSetChanged()
        header.invalidate()
        header.changedNodes()   // the actions change with select mode (#250)
        sidebar.invalidate()
    }

    private fun onTap(c: Clip) {
        if (selecting) {
            if (!selected.remove(c.id))
                selected.add(c.id)
            if (selected.isEmpty())
                selecting = false
            refreshViews()
            return
        }
        // Reelmark's own viewer (#408): the phone's default app may not play it; Open in... there
        openViewer(c)
    }

    private fun selectedClips() = shown.filter { it.id in selected }

    private fun share() {
        val s = selectedClips()
        if (s.isEmpty()) return
        // every file of a photo shot goes with it: the RAW and its JPEG (#302)
        val uris = s.flatMapTo(ArrayList()) { it.uris }
        val i = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, uris[0])
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
        }
        i.type = MediaItems.shareType(s.count { it.photo }, s.count { !it.photo })
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        a.startActivity(Intent.createChooser(i, if (s.all { it.photo }) "Share photos" else "Share"))
    }

    private fun delete() {
        val s = selectedClips()
        if (s.isEmpty()) return
        val photos = s.count { it.photo }
        val what = when {
            photos == 0 -> if (s.size == 1) "this clip" else "${s.size} clips"
            photos == s.size -> if (s.size == 1) "this photo" else "${s.size} photos"
            else -> "${s.size} items"
        }
        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle("Delete $what?")
                .setMessage(listOfNotNull(
                        if (photos < s.size) "A clip's proxy copy is deleted too." else null,   // #239
                        if (photos > 0) "A photo's files go together (a RAW and its JPEG)." else null).joinToString(" "))   // #302
                .setPositiveButton("Delete") { _, _ -> doDelete(s) }
                .setNegativeButton("Cancel", null).showThemed()
    }

    /** Deletes on the background thread (#42); clips Android wants confirmed (made by another
     *  app, e.g. after a reinstall) get the system's confirmation; deleted clips' notes go too. */
    private fun doDelete(s: List<Clip>) {
        selected.clear()
        selecting = false
        refreshViews()
        // the clips that stay, to know whether a take's last part goes (#379)
        val deleting = s.filter { !it.photo }.map { it.name }.toSet()
        val staying = all.filter { !it.photo && it.name !in deleting }.map { it.name }
        IO.execute {
            val needAsk = ArrayList<Uri>()
            val gone = ArrayList<String>()
            val asked = ArrayList<String>()   // takes whose clip waits for the system's confirmation
            val parts = ArrayList<Pair<String, List<MediaItems.Deleted>>>()   // each deleted part's outcome, by take (#422)
            for (c in s) {
                // every file of the item: a clip, or all of a photo's (#302)
                val outcomes = ArrayList<MediaItems.Deleted>()
                for (u in c.uris) {
                    outcomes += try {
                        if (a.contentResolver.delete(u, null, null) > 0) {
                            gone.add(u.toString())
                            MediaItems.Deleted.DELETED
                        } else MediaItems.Deleted.ABSENT
                    } catch (_: RecoverableSecurityException) {
                        needAsk.add(u)
                        MediaItems.Deleted.ASK
                    } catch (e: Exception) {
                        Log.w(TAG, "delete failed", e)
                        MediaItems.Deleted.FAILED
                    }
                }
                if (c.photo) {
                    Log.i(TAG, "deleted the photo ${c.name}: ${c.uris.size} file(s) (#302)")
                    continue
                }
                // and its take's track mode files, with the take's last part (#297, #379): not while
                // the clip waits for the system's confirmation (a cancel keeps the clip and its track)
                parts += TrackRules.Names.takeOf(c.name) to outcomes
                // and its proxy, which Media never shows (#239)
                for (pu in proxiesOf(a.contentResolver, c.name)) {
                    try {
                        if (a.contentResolver.delete(pu, null, null) > 0)
                            Log.i(TAG, "deleted the proxy of ${c.name} (#239)")
                    } catch (_: RecoverableSecurityException) {
                        needAsk.add(pu)
                    } catch (e: Exception) {
                        Log.w(TAG, "proxy delete failed", e)
                    }
                }
            }
            // each take's track, judged on all its parts deleted together (#422), only once the clips
            // themselves are gone (#404)
            for ((take, step) in MediaItems.trackSteps(parts)) {
                if (!TrackRules.Names.deleteWith(take, staying)) continue
                when (step) {
                    MediaItems.TrackStep.NOW -> deleteTrack(take)
                    MediaItems.TrackStep.AFTER_CONFIRM -> asked += take
                    MediaItems.TrackStep.KEEP -> Log.i(TAG, "a part of $take wasn't deleted: its track stays (#404, #422)")
                }
            }
            ClipNotes.removeAll(gone)   // one save for all of them (#89)
            a.ui.post {
                if (needAsk.isNotEmpty()) {
                    pendingDelete = needAsk
                    pendingTracks = asked
                    try {
                        a.startIntentSenderForResult(MediaStore.createDeleteRequest(a.contentResolver, needAsk).intentSender,
                                REQ_DELETE, null, 0, 0, 0)
                    } catch (e: Exception) {
                        Log.w(TAG, "delete request failed", e)
                    }
                }
                reload()
            }
        }
    }

    private fun importClip() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("video/*")
        try {
            a.startActivityForResult(i, REQ_IMPORT)
        } catch (_: Exception) {
            a.showToast("No file picker found")
        }
    }

    fun onActivityResult(req: Int, res: Int, data: Intent?) {
        if (req == REQ_DELETE) {
            val asked = pendingDelete
            if (res == Activity.RESULT_OK && asked != null)
                ClipNotes.removeAll(asked.map { it.toString() })   // one save (#89)
            // the confirmed takes' track files go now (#379)
            val tracks = pendingTracks
            if (res == Activity.RESULT_OK && tracks.isNotEmpty()) IO.execute { tracks.forEach { deleteTrack(it) } }
            pendingTracks = emptyList()
            pendingDelete = null
            reload()
            return
        }
        if (req != REQ_IMPORT || res != Activity.RESULT_OK)
            return
        val src = data?.data ?: return
        IO.execute {
            val imported = copyIn(src)
            a.ui.post {
                a.showToast(if (imported) "Clip imported" else "Import failed")
                reload()
            }
        }
    }

    /** Copies [src] into Movies/Reelmark. The copy stays hidden (pending) until complete; a
     *  failed copy leaves nothing (#43). */
    private fun copyIn(src: Uri): Boolean {
        val cr = a.contentResolver
        var dst: Uri? = null
        try {
            val type = cr.getType(src)?.takeIf { it.startsWith("video/") } ?: "video/mp4"
            val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(type) ?: "mp4"
            val cv = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "IMPORT_" + System.currentTimeMillis() + "." + ext)
                put(MediaStore.Video.Media.MIME_TYPE, type)
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/" + CineAppInterface.FOLDER)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val to = cr.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv) ?: throw IOException("no MediaStore entry")
            dst = to
            val copied = (cr.openInputStream(src) ?: throw IOException("can't open the file")).use { input ->
                (cr.openOutputStream(to) ?: throw IOException("can't open the file")).use { input.copyTo(it, 1 shl 16) }
            }
            if (copied == 0L)
                throw IOException("the file is empty")
            cr.update(to, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            return true
        } catch (e: Exception) {
            Log.w(TAG, "import failed", e)
            if (dst != null) {
                try {
                    cr.delete(dst, null, null)
                } catch (_: Exception) {
                    // nothing left to remove
                }
            }
            return false
        }
    }

    // ------------------------------------------------------------------------------------------

    private inner class Frame(c: Context) : ViewGroup(c) {
        override fun onMeasure(w: Int, h: Int) {
            val fw = MeasureSpec.getSize(w)
            val fh = MeasureSpec.getSize(h)
            setMeasuredDimension(fw, fh)
            val hh = Theme.dpi(60f)
            header.measure(exactly(fw), exactly(hh))
            val sw = minOf(Theme.dpi(300f), (fw * 0.75f).toInt())
            sidebar.measure(exactly(sw), exactly(fh - hh))
            grid.numColumns = maxOf(2, (fw / Theme.dp(if (landscape) 220f else 180f)).toInt())
            grid.measure(exactly(fw), exactly(fh - hh))
            viewer.view().measure(exactly(fw), exactly(fh))
        }

        private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val hh = header.measuredHeight
            header.layout(0, 0, r - l, hh)
            grid.layout(0, hh, r - l, b - t)
            sidebar.layout(0, hh, sidebar.measuredWidth, b - t)
            viewer.view().layout(0, 0, r - l, b - t)
        }
    }

    /** Header bar: sidebar toggle and title on the left, actions on the right. */
    private inner class Header(c: Context) : View(c) {
        private val bg = Theme.fill(Theme.PANEL)
        private val title = Theme.text(19f, Theme.TEXT, Theme.BOLD)
        private val icon = Theme.stroke(Theme.TEXT, 1.7f)
        private val small = Theme.text(14f, Theme.ACCENT, Theme.BOLD)

        override fun onDraw(c: Canvas) {
            val h = height.toFloat()
            val w = width.toFloat()
            val s = Theme.dp(24f)
            c.drawRect(0f, 0f, w, h, bg)
            Icons.draw(c, Icons.SIDEBAR, h / 2, h / 2, s, icon)
            val t = when {
                selecting -> "${selected.size} selected"
                goodOnly -> "Good takes"
                filter == MediaItems.Filter.CLIPS -> "Clips"
                filter == MediaItems.Filter.PHOTOS -> "Photos"
                else -> "All"
            }
            c.drawText(t, h, h / 2 + Theme.dp(7f), title)
            var x = w - h / 2
            if (selecting) {
                c.drawText("Done", x - small.measureText("Done") / 2, h / 2 + Theme.dp(5f), small)
                x -= h
                Icons.draw(c, Icons.TRASH, x, h / 2, s, icon)
                x -= h
                Icons.draw(c, Icons.SHARE, x, h / 2, s, icon)
            } else {
                Icons.draw(c, Icons.SORT, x, h / 2, s, icon)
                x -= h
                Icons.draw(c, Icons.SELECT, x, h / 2, s, icon)
                x -= h
                Icons.draw(c, Icons.IMPORT, x, h / 2, s, icon)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked != MotionEvent.ACTION_UP)
                return true
            val x = e.x
            val sl = height.toFloat()   // each action is a square slot
            act(if (x < sl) SIDEBAR else ((width - x) / sl).toInt())   // 0 = rightmost
            return true
        }

        /** The header's actions: [SIDEBAR], or a slot counted from the right (0 = rightmost). */
        private fun act(k: Int) {
            if (k == SIDEBAR) {
                sidebarOpen = !sidebarOpen
                sidebar.visibility = if (sidebarOpen) VISIBLE else GONE
                nodes.changed()
                return
            }
            if (selecting) {
                when (k) {
                    0 -> {
                        selecting = false
                        selected.clear()
                        refreshViews()
                    }
                    1 -> delete()
                    2 -> share()
                }
            } else {
                when (k) {
                    0 -> {
                        sort = (sort + 1) % 3
                        a.showToast(sortName())
                        applyFilter()
                    }
                    1 -> {
                        selecting = true
                        refreshViews()
                    }
                    2 -> importClip()
                }
            }
            nodes.changed()
        }

        private fun sortName() = when (sort) {
            0 -> "Newest first"
            1 -> "Oldest first"
            else -> "By name"
        }

        // TalkBack: the sidebar toggle and the actions, left to right as drawn, in the header's own
        // words (#250). Node 0 is the sidebar; nodes 1..3 are the actions from left (slot 2) to right
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = 4
            override fun bounds(i: Int, out: Rect) {
                val h = height
                if (i == 0) out.set(0, 0, h, h)
                else {
                    val k = 3 - i
                    out.set(width - (k + 1) * h, 0, width - k * h, h)
                }
            }
            override fun label(i: Int) = when {
                i == 0 -> if (sidebarOpen) "Hide the lists" else "Lists: all, clips, photos, good takes"
                selecting -> arrayOf("Share selected clips", "Delete selected clips", "Done selecting")[i - 1]
                else -> arrayOf("Import a clip", "Select clips", "Sort: " + sortName())[i - 1]
            }
            override fun enabled(i: Int) = !(selecting && (i == 1 || i == 2) && selected.isEmpty())
            override fun click(i: Int) = act(if (i == 0) SIDEBAR else 3 - i)
        })

        override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)

        fun changedNodes() {
            nodes.changed()
        }
    }

    /** Sidebar: the phone's name, then the clip lists. */
    private inner class Sidebar(c: Context) : View(c) {
        private val bg = Theme.fill(0xF0181716.toInt())
        private val dev = Theme.text(13f, Theme.TEXT_DIM, Theme.BOLD)
        private val item = Theme.text(17f, Theme.TEXT, Theme.BOLD)
        private val cnt = Theme.text(13f, Theme.TEXT_DIM, Theme.REG)
        private val sel = Theme.fill(Theme.PANEL_HI)

        override fun onDraw(c: Canvas) {
            val w = width.toFloat()
            val d = Theme.dp(1f)
            c.drawRect(0f, 0f, w, height.toFloat(), bg)
            c.drawText((Build.MANUFACTURER + " " + Build.MODEL).trim(), 20 * d, 34 * d, dev)
            for (i in 0 until LISTS) {
                val top = 52 * d + i * 64 * d
                if (listSelected(i))
                    c.drawRoundRect(12 * d, top, w - 12 * d, top + 58 * d, 10 * d, 10 * d, sel)
                c.drawText(listName(i), 24 * d, top + 26 * d, item)
                c.drawText(listCount(i), 24 * d, top + 46 * d, cnt)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                val d = Theme.dp(1f)
                choose(((e.y - 52 * d) / (64 * d)).toInt())
            }
            return true
        }

        /** The lists (#302): all, clips, photos, then the good takes. */
        private fun listName(i: Int) = if (i < 3) MediaItems.Filter.entries[i].title else "Good takes"

        private fun listSelected(i: Int) = if (i == 3) goodOnly else !goodOnly && filter.ordinal == i

        private fun listCount(i: Int): String {
            val photos = all.count { it.photo }
            val clips = all.size - photos
            return when (i) {
                0 -> "$clips " + (if (clips == 1) "clip" else "clips") + ", $photos " + (if (photos == 1) "photo" else "photos")
                1 -> "$clips " + if (clips == 1) "clip" else "clips"
                2 -> "$photos " + if (photos == 1) "photo" else "photos"
                else -> all.count { isGood(it) }.let { "$it " + if (it == 1) "clip" else "clips" }
            }
        }

        /** List [i] chosen (0 all, 1 clips, 2 photos, 3 good takes; anything else just closes the sidebar). */
        private fun choose(i: Int) {
            if (i in 0 until LISTS) {
                goodOnly = i == 3
                if (i < 3) filter = MediaItems.Filter.entries[i]
                applyFilter()
            }
            sidebarOpen = false
            visibility = GONE
            header.changedNodes()
        }

        // TalkBack: the lists with their counts, the one shown selected (#250, #302)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = LISTS
            override fun bounds(i: Int, out: Rect) {
                val d = Theme.dp(1f)
                val top = 52 * d + i * 64 * d
                out.set((12 * d).toInt(), top.toInt(), (width - 12 * d).toInt(), (top + 58 * d).toInt())
            }
            override fun label(i: Int): String = listName(i) + ", " + listCount(i)
            override fun selected(i: Int) = listSelected(i)
            override fun click(i: Int) = choose(i)
        })

        override fun getAccessibilityNodeProvider(): android.view.accessibility.AccessibilityNodeProvider = nodes

        override fun dispatchHoverEvent(e: MotionEvent) = nodes.onHover(e) || super.dispatchHoverEvent(e)
    }

    private inner class Adapter : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(i: Int): Any = shown[i]
        override fun getItemId(i: Int) = shown[i].id
        override fun getView(i: Int, v: View?, parent: ViewGroup?): View =
                ((v as? Tile) ?: Tile(a)).also { it.bind(shown[i]) }
        override fun isEmpty() = false
    }

    /** One clip: thumbnail, name, length, size and slate notes. */
    private inner class Tile(c: Context) : View(c) {
        var clip: Clip? = null
            private set
        private val bg = Theme.fill(Theme.PANEL)
        private val name = Theme.text(13f, Theme.TEXT, Theme.BOLD)
        private val meta = Theme.text(11.5f, Theme.TEXT_DIM, Theme.REG)
        private val dur = Theme.text(12f, Theme.TEXT, Theme.BOLD)
        private val durBg = Theme.fill(0xB0000000.toInt())
        private val selP = Theme.stroke(Theme.ACCENT, 3f)
        private val check = Theme.fill(Theme.ACCENT)
        private val checkInk = Theme.stroke(Theme.ACCENT_INK, 2.2f)
        private val star = Theme.text(15f, Theme.ACCENT, Theme.BOLD)
        private val bmp = Paint(Paint.FILTER_BITMAP_FLAG)
        private val r = RectF()
        private val src = Rect()

        fun bind(c: Clip) {
            clip = c
            // set again at every bind: the grid may give its recycled children its own delegate
            if (accessibilityDelegate !== tileDelegate) accessibilityDelegate = tileDelegate
            invalidate()
        }

        // TalkBack's click on a tile does what a tap does (open it, or select it in select mode);
        // the grid's own item click is touch only here (#250)
        private val tileDelegate = object : AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info)
                    info.isClickable = true
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
                    info.isSelected = selecting && clip?.id in selected
                }

                override fun performAccessibilityAction(host: View, action: Int, args: android.os.Bundle?): Boolean {
                    if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) {
                        clip?.let { onTap(it) } ?: return false
                        return true
                    }
                    return super.performAccessibilityAction(host, action, args)
                }
        }

        init {
            accessibilityDelegate = tileDelegate
        }

        override fun onMeasure(w: Int, h: Int) {
            val tw = MeasureSpec.getSize(w)
            setMeasuredDimension(tw, (tw * 9f / 16f + Theme.dp(70f)).toInt())   // name, details, colour (#212)
        }

        override fun onDraw(c: Canvas) {
            val clip = clip ?: return
            val w = width.toFloat()
            val th = w * 9f / 16f
            r.set(0f, 0f, w, height.toFloat())
            c.drawRoundRect(r, Theme.dp(8f), Theme.dp(8f), bg)
            val b = thumbs.get(clip.id)
            if (b == null) {
                load(clip)
            } else {
                // centre-crop to 16:9
                if (b.width / b.height.toFloat() > 16f / 9f) {
                    val cw = (b.height * 16f / 9f).toInt()
                    src.set((b.width - cw) / 2, 0, (b.width + cw) / 2, b.height)
                } else {
                    val ch = (b.width * 9f / 16f).toInt()
                    src.set(0, (b.height - ch) / 2, b.width, (b.height + ch) / 2)
                }
                r.set(0f, 0f, w, th)
                c.drawBitmap(b, src, r, bmp)
            }
            // a photo's badge says what it holds ("RAW + JPEG"); a clip's, its length (#302)
            val d = if (clip.photo) clip.label else fmtDur(clip.durationMs)
            val dw = dur.measureText(d) + Theme.dp(10f)
            r.set(w - dw - Theme.dp(6f), th - Theme.dp(24f), w - Theme.dp(6f), th - Theme.dp(6f))
            c.drawRoundRect(r, Theme.dp(4f), Theme.dp(4f), durBg)
            c.drawText(d, r.left + Theme.dp(5f), r.bottom - Theme.dp(5f), dur)
            var n = clip.name
            while (name.measureText(n) > w - Theme.dp(34f) && n.length > 4) n = n.dropLast(1)
            c.drawText(n, Theme.dp(8f), th + Theme.dp(20f), name)
            val s = if (clip.photo) null else SlateScreen.clipInfo(clip.uri.toString())
            var m = (if (clip.photo && clip.w > 0) "${clip.w}x${clip.h}  " else if (clip.h > 0) "${clip.h}p  " else "") +
                    String.format(Locale.US, "%.1f MB", clip.size / 1e6) + (if (s != null) "  " + SlateScreen.describeClip(s) else "")
            while (meta.measureText(m) > w - Theme.dp(12f) && m.length > 4) m = m.dropLast(1)
            c.drawText(m, Theme.dp(8f), th + Theme.dp(40f), meta)
            // the take's colour on a line of its own, so it isn't cut off: what the clip and the
            // proxy carry (#212)
            var note = SlateScreen.colourNote(s)
            if (note.isNotEmpty()) {
                while (meta.measureText(note) > w - Theme.dp(12f) && note.length > 4) note = note.dropLast(1)
                c.drawText(note, Theme.dp(8f), th + Theme.dp(58f), meta)
            }
            if (s != null && s.optBoolean("good"))
                c.drawText("★", w - Theme.dp(22f), th + Theme.dp(21f), star)
            // what TalkBack reads for the tile (#250): name, length, slate, good take, selected
            val desc = tileDescription(clip.name, if (clip.photo) "photo, " + clip.label else d,
                    if (s != null) SlateScreen.describeClip(s) else "", s?.optBoolean("good") == true, if (selecting) clip.id in selected else null)
            if (contentDescription != desc) contentDescription = desc
            if (selecting) {
                val on = clip.id in selected
                if (on) {
                    r.set(Theme.dp(1.5f), Theme.dp(1.5f), w - Theme.dp(1.5f), height - Theme.dp(1.5f))
                    c.drawRoundRect(r, Theme.dp(8f), Theme.dp(8f), selP)
                }
                val cs = Theme.dp(22f)
                val cc = Theme.dp(8f) + cs / 2
                c.drawCircle(cc, cc, cs / 2, if (on) check else durBg)
                if (on) Icons.draw(c, Icons.CHECK, cc, cc, cs * 0.8f, checkInk)
            }
        }
    }

    /** Debug test hook (media_delete_photo, #302): the newest photo shot is deleted, every file of
     *  it, without the dialog. */
    fun deleteNewestPhotoForTest() {
        IO.execute {
            val p = queryPhotos(a.contentResolver).maxByOrNull { it.added } ?: return@execute
            a.ui.post {
                Log.i(TAG, "test: deleting the newest photo ${p.name} (${p.label}): ${p.uris.size} file(s) (#302)")
                doDelete(listOf(p))
            }
        }
    }

    /** Takes whose track files go once the system's delete confirmation comes back (#379). */
    private var pendingTracks: List<String> = emptyList()

    /** Deletes [take]'s track files (background thread); logs only what was really deleted (#379). */
    private fun deleteTrack(take: String) {
        for (tu in trackFilesOf(a.contentResolver, take)) {
            try {
                if (a.contentResolver.delete(tu, null, null) > 0)
                    Log.i(TAG, "deleted $take's track file $tu (#297)")
            } catch (e: Exception) {
                Log.w(TAG, "track file delete failed", e)
            }
        }
    }

    /** Debug test hook (media_delete_clip, #297): the newest clip is deleted without the dialog, its
     *  proxy and track mode files with it. */
    fun deleteNewestClipForTest(tries: Int = 20) {
        val c = all.filter { !it.photo }.maxByOrNull { it.added }
        if (c == null) {   // the list loads in the background: wait for it
            if (tries > 0) a.ui.postDelayed({ deleteNewestClipForTest(tries - 1) }, 500)
            return
        }
        Log.i(TAG, "test: deleting the newest clip ${c.name} (#297)")
        doDelete(listOf(c))
    }

    /** Debug test hook (media_filter): the list shown (all, clips, photos). */
    fun showForTest(f: MediaItems.Filter) {
        filter = f
        goodOnly = false
        applyFilter()
    }

    /** Tiles on screen now (self-test). */
    fun tilesShown() = grid.childCount

    /** Items in the list, clips and photos (self-test). */
    fun clipCount() = shown.size

    /** Redraws every tile (self-test: redraws must not ask for thumbnails again). */
    fun redrawTiles() {
        for (i in 0 until grid.childCount) grid.getChildAt(i).invalidate()
    }

    private fun load(c: Clip) {
        val id = c.id
        if (id in loading || id in failed)
            return
        loading.add(id)
        thumbnailLoads++
        IO.execute {
            val got = try {
                a.contentResolver.loadThumbnail(c.uri, Size(512, 288), null)
            } catch (_: Exception) {
                null   // a broken or empty file has no thumbnail
            }
            a.ui.post {
                loading.remove(id)
                if (got == null) {
                    failed.add(id)
                    return@post
                }
                thumbs.put(id, got)
                // redraw only the tile showing this clip, not the whole grid
                for (i in 0 until grid.childCount) {
                    val v = grid.getChildAt(i)
                    if (v is Tile && v.clip?.id == id)
                        v.invalidate()
                }
            }
        }
    }

    companion object {
        private const val TAG = "MediaScreen"
        private const val REQ_IMPORT = 41
        private const val REQ_DELETE = 42

        /** One small pool shared by every Media screen of the process, with daemon threads: a
         *  rebuilt screen adds no threads (#125). */
        private val IO: ExecutorService = Executors.newFixedThreadPool(2) { r -> Thread(r, "rm-media").apply { isDaemon = true } }
        /** Opening a clip has a thread of its own (#439). */
        private val OPEN: ExecutorService = Executors.newSingleThreadExecutor { r -> Thread(r, "rm-media-open").apply { isDaemon = true } }

        private var pruned = false

        /** Static so it outlives a screen rebuilt while the confirmation was open (#90); after a
         *  process death the notes of clips that are gone are pruned on reload instead. */
        private var pendingDelete: List<Uri>? = null

        /** Whether a result with this request code belongs to the Media screen. */
        /** The header's sidebar toggle, as opposed to an action slot (#250). */
        private const val SIDEBAR = -1

        /** The sidebar's lists: all, clips, photos, good takes (#302). */
        private const val LISTS = 4

        /** Reelmark's photos (Pictures/Reelmark), one item per shot (#302); empty when the query fails. */
        fun queryPhotos(cr: ContentResolver): List<Clip> {
            val base = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val cols = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.MIME_TYPE,
                    MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.SIZE, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT)
            val where = MediaStore.Images.Media.RELATIVE_PATH + " LIKE ?"
            val args = arrayOf(Environment.DIRECTORY_PICTURES + "/" + app.reelmark.camera.rec.StillWriter.FOLDER + "/%")
            val files = ArrayList<MediaItems.PhotoFile>()
            try {
                cr.query(base, cols, where, args, null)?.use { c ->
                    while (c.moveToNext())
                        files.add(MediaItems.PhotoFile(c.getLong(0), c.getString(1) ?: "", c.getString(2) ?: "image/*", c.getLong(3),
                                c.getLong(4), c.getInt(5), c.getInt(6)))
                }
            } catch (e: Exception) {
                Log.w(TAG, "photo query failed", e)
                return emptyList()
            }
            return MediaItems.group(files).map { s ->
                val m = s.main
                Clip(MediaItems.photoKey(m.id), ContentUris.withAppendedId(base, m.id), s.base, 0, s.added, s.size, m.w, m.h,
                        photo = true, uris = s.files.map { ContentUris.withAppendedId(base, it.id) }, label = s.label, mime = m.mime)
            }
        }

        fun handles(requestCode: Int) = requestCode == REQ_IMPORT || requestCode == REQ_DELETE

        /** Reelmark's clips, newest first; null when the query failed (a failed query must not
         *  prune notes). */
        fun query(cr: ContentResolver): List<Clip>? {
            val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val cols = arrayOf(MediaStore.Video.Media._ID, MediaStore.Video.Media.DISPLAY_NAME, MediaStore.Video.Media.DURATION,
                    MediaStore.Video.Media.DATE_ADDED, MediaStore.Video.Media.SIZE, MediaStore.Video.Media.WIDTH, MediaStore.Video.Media.HEIGHT)
            // the clips themselves: Movies/Reelmark/ exactly (not Movies/ReelmarkOld, #55), not their
            // proxies (Movies/Reelmark/Proxy) and not clips still being written
            val where = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Video.Media.RELATIVE_PATH + " NOT LIKE ?"
            val folder = Environment.DIRECTORY_MOVIES + "/" + CineAppInterface.FOLDER
            val args = arrayOf("$folder/%", "$folder/Proxy%")
            try {
                cr.query(base, cols, where, args, MediaStore.Video.Media.DATE_ADDED + " DESC")?.use { c ->
                    val out = ArrayList<Clip>()
                    while (c.moveToNext()) {
                        val id = c.getLong(0)
                        out.add(Clip(id, ContentUris.withAppendedId(base, id), c.getString(1) ?: "", c.getLong(2),
                                c.getLong(3), c.getLong(4), c.getInt(5), c.getInt(6)))
                    }
                    return out
                }
            } catch (e: Exception) {
                Log.w(TAG, "query failed", e)
            }
            return null
        }

        /** [clipName]'s track mode files in Documents/Reelmark (#297). */
        private fun trackFilesOf(cr: ContentResolver, clipName: String): List<Uri> {
            if (clipName.isEmpty()) return emptyList()
            val base = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val stem = TrackRules.Names.takeOf(clipName)
            val where = MediaStore.Files.FileColumns.RELATIVE_PATH + " LIKE ? AND (" + MediaStore.Files.FileColumns.DISPLAY_NAME + " = ? OR " +
                    MediaStore.Files.FileColumns.DISPLAY_NAME + " = ?)"
            val args = arrayOf(Environment.DIRECTORY_DOCUMENTS + "/" + MotionTrack.FOLDER + "%", TrackRules.Names.csv(stem), TrackRules.Names.json(stem))
            val out = ArrayList<Uri>()
            try {
                cr.query(base, arrayOf(MediaStore.Files.FileColumns._ID), where, args, null)?.use { c ->
                    while (c.moveToNext()) out.add(ContentUris.withAppendedId(base, c.getLong(0)))
                }
            } catch (e: Exception) {
                Log.w(TAG, "track file query failed", e)
            }
            return out
        }

        /** The MediaStore entries of [clipName]'s proxy in Movies/Reelmark/Proxy (#239). */
        internal fun proxiesOf(cr: ContentResolver, clipName: String): List<Uri> {
            if (clipName.isEmpty()) return emptyList()
            val base = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            val where = MediaStore.Video.Media.RELATIVE_PATH + " LIKE ? AND " + MediaStore.Video.Media.DISPLAY_NAME + " = ?"
            val args = arrayOf(Environment.DIRECTORY_MOVIES + "/" + CineAppInterface.FOLDER + "/Proxy%", ClipRecorder.proxyNameOf(clipName))
            val out = ArrayList<Uri>()
            try {
                cr.query(base, arrayOf(MediaStore.Video.Media._ID), where, args, null)?.use { c ->
                    while (c.moveToNext())
                        out.add(ContentUris.withAppendedId(base, c.getLong(0)))
                }
            } catch (e: Exception) {
                Log.w(TAG, "proxy query failed", e)
            }
            return out
        }

        /** A tile's spoken description (#250): the clip's name without '.mp4', its length, its
         *  slate, 'good take', and in select mode 'selected' or 'not selected'. Pure; unit-tested. */
        fun tileDescription(name: String, length: String, slate: String, good: Boolean, selected: Boolean?): String =
                listOfNotNull(name.removeSuffix(".mp4"), length, slate.trim().replace(Regex("\\s+"), " ").ifEmpty { null },
                        if (good) "good take" else null, selected?.let { if (it) "selected" else "not selected" }).joinToString(", ")

        fun fmtDur(ms: Long): String {
            val s = ms / 1000
            return if (s >= 3600) String.format(Locale.US, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60)
            else String.format(Locale.US, "%d:%02d", s / 60, s % 60)
        }
    }
}
