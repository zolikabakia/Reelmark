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

/** The Media tab: Reelmark's clips (Movies/Reelmark), newest first, as a grid of thumbnails.
 *  Header: sidebar toggle, title, import, select and sort. In select mode: share and delete.
 */
internal class MediaScreen(private val a: CineActivity) {
    class Clip(val id: Long, val uri: Uri, val name: String, val durationMs: Long, val added: Long,
               val size: Long, val w: Int, val h: Int)

    private val header = Header(a)
    private val grid = GridView(a).apply { contentDescription = "Clips" }   // named for TalkBack (#250)
    private val sidebar = Sidebar(a)
    private val frame = Frame(a)
    private val all = ArrayList<Clip>()
    private val shown = ArrayList<Clip>()
    private val selected = HashSet<Long>()
    private var selecting = false
    private var sidebarOpen = false
    private var goodOnly = false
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
                failed.clear()   // a fresh list: thumbnails that failed before get one more try
                applyFilter()
            }
        }
    }

    private fun isGood(c: Clip) = ClipNotes.isGood(c.uri.toString())   // in memory: no JSON parsing per draw (#40)

    private fun applyFilter() {
        shown.clear()
        all.filterTo(shown) { !goodOnly || isGood(it) }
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
        val i = Intent(Intent.ACTION_VIEW).setDataAndType(c.uri, "video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            a.startActivity(i)
        } catch (_: Exception) {
            a.showToast("No video player found")
        }
    }

    private fun selectedClips() = shown.filter { it.id in selected }

    private fun share() {
        val s = selectedClips()
        if (s.isEmpty()) return
        val i = if (s.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, s[0].uri)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, s.mapTo(ArrayList()) { it.uri })
        }
        i.type = "video/*"
        i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        a.startActivity(Intent.createChooser(i, "Share clips"))
    }

    private fun delete() {
        val s = selectedClips()
        if (s.isEmpty()) return
        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(if (s.size == 1) "Delete this clip?" else "Delete ${s.size} clips?")
                .setMessage(if (s.size == 1) "Its proxy copy is deleted too." else "Their proxy copies are deleted too.")   // #239
                .setPositiveButton("Delete") { _, _ -> doDelete(s) }
                .setNegativeButton("Cancel", null).show()
    }

    /** Deletes on the background thread (#42); clips Android wants confirmed (made by another
     *  app, e.g. after a reinstall) get the system's confirmation; deleted clips' notes go too. */
    private fun doDelete(s: List<Clip>) {
        selected.clear()
        selecting = false
        refreshViews()
        IO.execute {
            val needAsk = ArrayList<Uri>()
            val gone = ArrayList<String>()
            for (c in s) {
                try {
                    if (a.contentResolver.delete(c.uri, null, null) > 0)
                        gone.add(c.uri.toString())
                } catch (_: RecoverableSecurityException) {
                    needAsk.add(c.uri)
                } catch (e: Exception) {
                    Log.w(TAG, "delete failed", e)
                }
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
            ClipNotes.removeAll(gone)   // one save for all of them (#89)
            a.ui.post {
                if (needAsk.isNotEmpty()) {
                    pendingDelete = needAsk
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
        }

        private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

        override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
            val hh = header.measuredHeight
            header.layout(0, 0, r - l, hh)
            grid.layout(0, hh, r - l, b - t)
            sidebar.layout(0, hh, sidebar.measuredWidth, b - t)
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
                else -> "All clips"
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
                i == 0 -> if (sidebarOpen) "Hide clip lists" else "Clip lists"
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
            val names = arrayOf("All clips", "Good takes")
            val counts = intArrayOf(all.size, all.count { isGood(it) })
            for (i in 0..1) {
                val top = 52 * d + i * 64 * d
                if ((i == 1) == goodOnly)
                    c.drawRoundRect(12 * d, top, w - 12 * d, top + 58 * d, 10 * d, 10 * d, sel)
                c.drawText(names[i], 24 * d, top + 26 * d, item)
                c.drawText(counts[i].toString() + if (counts[i] == 1) " clip" else " clips", 24 * d, top + 46 * d, cnt)
            }
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP) {
                val d = Theme.dp(1f)
                choose(((e.y - 52 * d) / (64 * d)).toInt())
            }
            return true
        }

        /** List [i] chosen (0 all clips, 1 good takes; anything else just closes the sidebar). */
        private fun choose(i: Int) {
            if (i == 0 || i == 1) {
                goodOnly = i == 1
                applyFilter()
            }
            sidebarOpen = false
            visibility = GONE
            header.changedNodes()
        }

        // TalkBack: the two clip lists with their counts, the one shown selected (#250)
        private val nodes = ItemNodes(this, object : ItemNodes.Items {
            override fun count() = 2
            override fun bounds(i: Int, out: Rect) {
                val d = Theme.dp(1f)
                val top = 52 * d + i * 64 * d
                out.set((12 * d).toInt(), top.toInt(), (width - 12 * d).toInt(), (top + 58 * d).toInt())
            }
            override fun label(i: Int): String {
                val n = if (i == 0) all.size else all.count { isGood(it) }
                return (if (i == 0) "All clips, " else "Good takes, ") + n + if (n == 1) " clip" else " clips"
            }
            override fun selected(i: Int) = (i == 1) == goodOnly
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
            val d = fmtDur(clip.durationMs)
            val dw = dur.measureText(d) + Theme.dp(10f)
            r.set(w - dw - Theme.dp(6f), th - Theme.dp(24f), w - Theme.dp(6f), th - Theme.dp(6f))
            c.drawRoundRect(r, Theme.dp(4f), Theme.dp(4f), durBg)
            c.drawText(d, r.left + Theme.dp(5f), r.bottom - Theme.dp(5f), dur)
            var n = clip.name
            while (name.measureText(n) > w - Theme.dp(34f) && n.length > 4) n = n.dropLast(1)
            c.drawText(n, Theme.dp(8f), th + Theme.dp(20f), name)
            val s = SlateScreen.clipInfo(clip.uri.toString())
            var m = (if (clip.h > 0) "${clip.h}p  " else "") + String.format(Locale.US, "%.1f MB", clip.size / 1e6) +
                    (if (s != null) "  " + SlateScreen.describeClip(s) else "")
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
            val desc = tileDescription(clip.name, d, if (s != null) SlateScreen.describeClip(s) else "", s?.optBoolean("good") == true,
                    if (selecting) clip.id in selected else null)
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

    /** Tiles on screen now (self-test). */
    fun tilesShown() = grid.childCount

    /** Clips in the list (self-test). */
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

        private var pruned = false

        /** Static so it outlives a screen rebuilt while the confirmation was open (#90); after a
         *  process death the notes of clips that are gone are pruned on reload instead. */
        private var pendingDelete: List<Uri>? = null

        /** Whether a result with this request code belongs to the Media screen. */
        /** The header's sidebar toggle, as opposed to an action slot (#250). */
        private const val SIDEBAR = -1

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

        /** The MediaStore entries of [clipName]'s proxy in Movies/Reelmark/Proxy (#239). */
        private fun proxiesOf(cr: ContentResolver, clipName: String): List<Uri> {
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
