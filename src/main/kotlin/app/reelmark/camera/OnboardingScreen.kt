package app.reelmark.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import app.reelmark.camera.ui.Icons

/** First start: a short checklist of what Reelmark may use. Tapping a row asks Android for that
 *  permission; the row's box ticks when it is granted. Continue needs the camera.
 */
internal class OnboardingScreen(private val a: CineActivity, done: () -> Unit) {
    private val scroll = ScrollView(a)
    private val rows: List<Row>
    private val go: TextView
    /** When the last request was made, and whether Android wanted a rationale just before it. */
    private var askedAt = 0L
    private var rationaleBefore = false

    init {
        scroll.setBackgroundColor(Theme.BG)
        scroll.isFillViewport = true
        scroll.isClickable = true
        val col = LinearLayout(a)
        col.orientation = LinearLayout.VERTICAL
        col.gravity = Gravity.CENTER_HORIZONTAL
        val pad = Theme.dpi(28f)
        col.setPadding(pad, Theme.dpi(72f), pad, Theme.dpi(40f))
        scroll.addView(col)

        col.addView(Logo(a), LinearLayout.LayoutParams(Theme.dpi(72f), Theme.dpi(72f)))
        col.addView(text(26f, Theme.TEXT, "Reelmark"), lp(Theme.dpi(12f)))
        col.addView(text(15f, Theme.TEXT_DIM, "Before the first take, allow what you want to use:"), lp(Theme.dpi(6f)))

        // the widths follow the screen's real width, also after it turns (#237): set from the
        // width now, and again whenever the screen's width changes
        val screenW = a.resources.displayMetrics.widthPixels
        rows = ITEMS.mapIndexed { i, (name, line) ->
            Row(a, name, line).also { row ->
                row.setOnClickListener { ask(i) }
                col.addView(row, LinearLayout.LayoutParams(fit(screenW, pad, ROW_MAX_DP), Theme.dpi(76f)).apply {
                    topMargin = Theme.dpi(if (i == 0) 30f else 6f)
                })
            }
        }
        col.addView(View(a), LinearLayout.LayoutParams(1, 0, 1f))
        go = text(17f, Theme.ACCENT_INK, "Continue")
        go.setOnClickListener {
            if (a.hasCameraPermission())
                done()
        }
        col.addView(go, LinearLayout.LayoutParams(fit(screenW, pad, GO_MAX_DP), Theme.dpi(54f)).apply {
            topMargin = Theme.dpi(28f)
        })
        scroll.addOnLayoutChangeListener { _, l, _, r, _, ol, _, or, _ ->
            val w = r - l
            if (w > 0 && w != or - ol) {
                // posted: a layout pass can't be asked for from inside one
                scroll.post {
                    for (row in rows) row.layoutParams = row.layoutParams.apply { width = fit(w, pad, ROW_MAX_DP) }
                    go.layoutParams = go.layoutParams.apply { width = fit(w, pad, GO_MAX_DP) }
                    Log.i("Reelmark", "onboarding laid out for a ${w} px wide screen: rows ${fit(w, pad, ROW_MAX_DP)} px (#237)")
                }
            }
        }
        refresh()
    }

    private fun fit(screenW: Int, pad: Int, maxDp: Float) = rowWidth(screenW, pad, Theme.dpi(maxDp))

    private fun text(sp: Float, color: Int, s: String) = TextView(a).apply {
        textSize = sp
        setTextColor(color)
        typeface = Theme.BOLD
        text = s
        gravity = Gravity.CENTER
    }

    private fun lp(top: Int) = LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = top }

    fun view(): View = scroll

    private fun perms(i: Int) = perms(i, Build.VERSION.SDK_INT)

    private fun granted(i: Int) = rowGranted(i, Build.VERSION.SDK_INT) { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

    /** The permission the last ask was judged by (#423). */
    private var askedPerm = ""

    private fun ask(i: Int) {
        if (granted(i))
            return
        // the first one still missing decides (1.1.4, #423): with videos allowed and only the photos
        // blocked, the row offers the settings instead of doing nothing
        val p = firstMissing(i, Build.VERSION.SDK_INT) { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ?: perms(i)[0]
        askedPerm = p
        // After a second "Don't allow", Android answers at once without asking: then the only way
        // is the app's page in the system settings, so offer that instead of doing nothing (#52).
        // "Blocked" is set only from a real refusal (see onResult), not from having asked once:
        // a dismissed dialog or an auto-reset permission still gets the system dialog (#93).
        if (Prefs.sp.getBoolean(blockedKey(p), false) && !a.shouldShowRequestPermissionRationale(p)) {
            offerSettings(i)
            return
        }
        rationaleBefore = a.shouldShowRequestPermissionRationale(p)
        askedAt = SystemClock.uptimeMillis()
        a.requestPermissions(perms(i), REQUEST_BASE + i)
    }

    /** The system's answer to a request made by ask(). */
    fun onResult(requestCode: Int, permissions: Array<out String>, results: IntArray) {
        val i = requestCode - REQUEST_BASE
        if (i !in ITEMS.indices || permissions.isEmpty() || results.isEmpty())
            return
        val p = askedPerm.ifEmpty { perms(i)[0] }
        val k = permissions.indexOf(p).takeIf { it >= 0 && it < results.size } ?: 0
        val denied = results[k] != PackageManager.PERMISSION_GRANTED
        val took = SystemClock.uptimeMillis() - askedAt
        // Android won't ask again when it refused without a rationale after having wanted one
        // (the second "Don't allow"), or answered so fast that no dialog can have been shown.
        val blocked = denied && !a.shouldShowRequestPermissionRationale(p) && (rationaleBefore || took < 250)
        Prefs.sp.edit().putBoolean(blockedKey(p), blocked).apply()
        if (blocked && took < 250)
            offerSettings(i)   // nothing was shown: say why at once
    }

    private fun offerSettings(i: Int) {
        AlertDialog.Builder(a, android.R.style.Theme_Material_Dialog_Alert)
                .setTitle(ITEMS[i].first + " is turned off")
                .setMessage("Android won't ask again. Turn it on in Reelmark's app settings (Permissions), then come back.")
                .setPositiveButton("Open settings") { _, _ ->
                    try {
                        a.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", a.packageName, null)))
                    } catch (_: Exception) {
                        // no settings app: nothing else to offer
                    }
                }
                .setNegativeButton("Not now", null).showThemed()
    }

    fun refresh() {
        for ((i, row) in rows.withIndex()) {
            val g = granted(i)
            row.setChecked(g)
            // granted (e.g. in the system settings): not blocked any more, so a later revoke gets
            // the system dialog again instead of the settings offer (#122); each of the row's
            // permissions on its own (1.1.6, #453: only the first's mark was cleared, so photos
            // blocked once offered the settings for good)
            val clear = blockedToClear(i, Build.VERSION.SDK_INT) { a.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
                    .filter { Prefs.sp.getBoolean(it, false) }
            if (clear.isNotEmpty())
                Prefs.sp.edit().apply { clear.forEach { remove(it) } }.apply()
        }
        val ok = a.hasCameraPermission()
        go.background = GradientDrawable().apply {
            setColor(if (ok) Theme.ACCENT else Theme.PANEL_HI)
            cornerRadius = Theme.dp(12f)
        }
        go.setTextColor(if (ok) Theme.ACCENT_INK else Theme.TEXT_OFF)
    }

    /** One permission: a tick box, a name and a sentence. */
    private class Row(c: Context, private val name: String, private val line: String) : View(c) {
        private var checked = false
        private val box = Theme.stroke(Theme.ACCENT, 2.2f)
        private val boxFill = Theme.fill(Theme.ACCENT)
        private val tick = Theme.stroke(Theme.ACCENT_INK, 2.6f)
        private val big = Theme.text(17f, Theme.TEXT, Theme.BOLD)
        private val small = Theme.text(13.5f, Theme.TEXT_DIM, Theme.REG)
        private val bg = Theme.fill(Theme.PANEL)
        private val r = RectF()

        init {
            contentDescription = name
        }

        fun setChecked(v: Boolean) {
            checked = v
            invalidate()
        }

        override fun onDraw(c: Canvas) {
            r.set(0f, 0f, width.toFloat(), height.toFloat())
            c.drawRoundRect(r, Theme.dp(12f), Theme.dp(12f), bg)
            val s = Theme.dp(26f)
            val x = Theme.dp(16f)
            val cy = height / 2f
            r.set(x, cy - s / 2, x + s, cy + s / 2)
            if (checked) {
                c.drawRoundRect(r, Theme.dp(5f), Theme.dp(5f), boxFill)
                Icons.draw(c, Icons.CHECK, r.centerX(), r.centerY(), s * 0.85f, tick, turn = false)   // (#437)
            } else {
                c.drawRoundRect(r, Theme.dp(5f), Theme.dp(5f), box)
            }
            val tx = x + s + Theme.dp(16f)
            c.drawText(name, tx, cy - Theme.dp(4f), big)
            var l = line
            val max = width - tx - Theme.dp(10f)
            while (small.measureText(l) > max && l.length > 4)
                l = l.dropLast(2)
            if (l != line) l = l.dropLast(1) + "…"
            c.drawText(l, tx, cy + Theme.dp(18f), small)
        }

        override fun onTouchEvent(e: MotionEvent): Boolean {
            if (e.actionMasked == MotionEvent.ACTION_UP)
                performClick()
            return true
        }

        override fun performClick() = super.performClick()
    }

    /** The app mark, drawn (same shapes as the launcher icon). */
    private class Logo(c: Context) : View(c) {
        private val amber = Theme.fill(Theme.ACCENT)
        private val ring = Theme.stroke(Theme.ACCENT, 5f)
        private val red = Theme.fill(Theme.REC)

        override fun onDraw(c: Canvas) {
            val s = minOf(width, height).toFloat()
            val cx = width / 2f
            val cy = height / 2f
            ring.strokeWidth = s * 0.11f
            c.drawCircle(cx, cy, s * 0.42f, ring)
            val hole = s * 0.09f
            c.drawCircle(cx, cy - s * 0.2f, hole, amber)
            c.drawCircle(cx - s * 0.19f, cy + s * 0.12f, hole, amber)
            c.drawCircle(cx + s * 0.19f, cy + s * 0.12f, hole, amber)
            c.drawCircle(cx, cy, s * 0.07f, red)
        }
    }

    companion object {
        private const val REQUEST_BASE = 10
        private const val ROW_MAX_DP = 480f
        private const val GO_MAX_DP = 420f

        /** A row's (or the button's) width on a screen [screenW] wide with [pad] on each side: at
         *  most [max], never wider than the screen (#237). Pure; unit-tested. */
        fun rowWidth(screenW: Int, pad: Int, max: Int): Int = minOf(max, screenW - 2 * pad).coerceAtLeast(0)

        private val ITEMS = listOf(
                "Camera" to "Needed to show the picture and record clips.",
                "Microphone" to "Records sound with your clips.",
                "Videos and photos" to "Lets the Media tab list and play your clips and photos.",
                "Location" to "Optional: notes where each clip was shot.",
        )

        private fun blockedKey(p: String) = "blocked_$p"

        /** The 'blocked' marks to forget for row [i] (#453): one for each of its permissions that is
         *  granted now. Pure; unit-tested. */
        fun blockedToClear(i: Int, sdk: Int, granted: (String) -> Boolean): List<String> =
                perms(i, sdk).filter(granted).map { blockedKey(it) }

        /** The permissions each row asks for. Location asks for precise and approximate
         *  together: Android then offers the choice, or the upgrade from approximate to precise. */
        @SuppressLint("InlinedApi")   // READ_MEDIA_* are only names, used only when sdk >= 33 (34)
        fun perms(i: Int, sdk: Int): Array<String> = when (i) {
            0 -> arrayOf(Manifest.permission.CAMERA)
            1 -> arrayOf(Manifest.permission.RECORD_AUDIO)
            // videos and photos together, so Media lists photos from before a reinstall too (#395);
            // Android 14 may give a chosen few (its partial access)
            2 -> when {
                sdk >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES,
                        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                sdk >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
        }

        /** The permission that must be granted for a row to count as allowed: the first one.
         *  For Location that is the precise one, the only one GPS tagging can use (#112): with
         *  only 'Approximate' the row stays open and a tap asks again (#132). Unit-tested. */
        fun needed(i: Int, sdk: Int) = perms(i, sdk)[0]

        /** What a row needs granted to count as allowed (1.1.2, #405): the first permission, and on
         *  Android 13+ for Videos and photos the photos too, so an install updated from 1.1.0 (videos
         *  only) is asked again. Android 14's 'a chosen few' isn't required. Pure; unit-tested. */
        @SuppressLint("InlinedApi")
        fun required(i: Int, sdk: Int): List<String> =
                if (i == 2 && sdk >= 33) listOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_IMAGES)
                else listOf(needed(i, sdk))

        fun rowGranted(i: Int, sdk: Int, granted: (String) -> Boolean): Boolean = required(i, sdk).all(granted)

        /** The first permission row [i] still lacks, which decides whether Android will ask again
         *  (#423); null when it has them all. Pure; unit-tested. */
        fun firstMissing(i: Int, sdk: Int, granted: (String) -> Boolean): String? = required(i, sdk).firstOrNull { !granted(it) }
    }
}
