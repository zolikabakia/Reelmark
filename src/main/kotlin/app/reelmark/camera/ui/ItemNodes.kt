package app.reelmark.camera.ui

import android.graphics.Rect
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeProvider

/** Accessibility for a view that draws several tappable items itself (the readouts, tool icons,
 *  chips and tabs, #242): one virtual node per item, with its label, enabled and selected state,
 *  its place on the screen and a click action that does what a tap does. TalkBack can then move
 *  to each item, read it and activate it; touch exploration finds the item under the finger. */
class ItemNodes(private val host: View, private val items: Items) : AccessibilityNodeProvider() {
    /** The items, as the host view knows them. */
    interface Items {
        fun count(): Int
        /** The item's rectangle in the host view's coordinates. */
        fun bounds(i: Int, out: Rect)
        fun label(i: Int): String
        fun enabled(i: Int): Boolean = true
        fun selected(i: Int): Boolean = false
        /** Whether the item does something when tapped (a readout-only tile isn't, #250). */
        fun clickable(i: Int): Boolean = true
        /** Whether slot [i] is an item at all: a gap (the record button's place in the landscape
         *  tool rail) gets no node, so TalkBack never stops on an unlabelled dead button (#257). */
        fun present(i: Int): Boolean = true
        /** What a tap on the item does. */
        fun click(i: Int)

        /** Whether the item moves through a range with TalkBack's scroll actions (a scrub bar). */
        fun scrollable(i: Int): Boolean = false

        /** One step forward or back through the range; true when it moved. */
        fun scroll(i: Int, forward: Boolean): Boolean = false
    }

    private var focused = NONE
    private var hovered = NONE
    private val r = Rect()
    private val loc = IntArray(2)

    init {
        host.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    override fun createAccessibilityNodeInfo(id: Int): AccessibilityNodeInfo? {
        if (id == HOST_VIEW_ID) {
            val info = AccessibilityNodeInfo(host)
            host.onInitializeAccessibilityNodeInfo(info)
            for (i in 0 until items.count())
                if (items.present(i)) info.addChild(host, i)
            return info
        }
        if (id !in 0 until items.count() || !items.present(id))
            return null
        val info = AccessibilityNodeInfo(host, id)
        info.packageName = host.context.packageName
        info.className = "android.widget.Button"
        info.setSource(host, id)
        info.setParent(host)
        info.contentDescription = items.label(id)
        val canClick = items.enabled(id) && items.clickable(id)
        info.isEnabled = items.enabled(id)
        info.isClickable = canClick
        info.isSelected = items.selected(id)
        info.isFocusable = true
        info.isVisibleToUser = host.isShown
        items.bounds(id, r)
        host.getLocationOnScreen(loc)
        r.offset(loc[0], loc[1])
        info.setBoundsInScreen(r)
        if (canClick)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
        else
            info.className = "android.widget.TextView"
        if (items.scrollable(id)) {
            info.className = "android.widget.SeekBar"
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
        info.isAccessibilityFocused = focused == id
        info.addAction(if (focused == id) AccessibilityNodeInfo.AccessibilityAction.ACTION_CLEAR_ACCESSIBILITY_FOCUS
                       else AccessibilityNodeInfo.AccessibilityAction.ACTION_ACCESSIBILITY_FOCUS)
        return info
    }

    override fun performAction(id: Int, action: Int, arguments: Bundle?): Boolean {
        if (id == HOST_VIEW_ID)
            return host.performAccessibilityAction(action, arguments)
        if (id !in 0 until items.count() || !items.present(id))
            return false
        return when (action) {
            AccessibilityNodeInfo.ACTION_CLICK -> {
                if (!items.enabled(id) || !items.clickable(id)) return false
                items.click(id)
                send(id, AccessibilityEvent.TYPE_VIEW_CLICKED)
                true
            }
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
                if (!items.scrollable(id)) return false
                val moved = items.scroll(id, action == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                if (moved) send(id, AccessibilityEvent.TYPE_VIEW_SCROLLED)
                moved
            }
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS -> {
                if (focused == id) return false
                if (focused != NONE) send(focused, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                focused = id
                host.invalidate()
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED)
                true
            }
            AccessibilityNodeInfo.ACTION_CLEAR_ACCESSIBILITY_FOCUS -> {
                if (focused != id) return false
                focused = NONE
                host.invalidate()
                send(id, AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUS_CLEARED)
                true
            }
            else -> false
        }
    }

    /** Touch exploration (TalkBack): the item under the finger is announced. Call from the host's
     *  dispatchHoverEvent; true if handled. */
    fun onHover(e: MotionEvent): Boolean {
        val am = host.context.getSystemService(AccessibilityManager::class.java) ?: return false
        if (!am.isEnabled || !am.isTouchExplorationEnabled)
            return false
        val i = when (e.actionMasked) {
            MotionEvent.ACTION_HOVER_ENTER, MotionEvent.ACTION_HOVER_MOVE -> at(e.x.toInt(), e.y.toInt())
            else -> NONE
        }
        if (i != hovered) {
            val old = hovered
            hovered = i
            if (i != NONE) send(i, AccessibilityEvent.TYPE_VIEW_HOVER_ENTER)
            if (old != NONE) send(old, AccessibilityEvent.TYPE_VIEW_HOVER_EXIT)
        }
        return i != NONE
    }

    /** The item states changed (labels, selection): accessibility services read them afresh. */
    fun changed() {
        val am = host.context.getSystemService(AccessibilityManager::class.java) ?: return
        if (!am.isEnabled) return
        // only a real change is announced: the readouts refresh every second, and an event each
        // time kept accessibility services from ever seeing the screen settle (0.4.0)
        val now = signature()
        if (now == lastSignature) return
        lastSignature = now
        if (host.isAttachedToWindow)
            host.parent?.let {
                val ev = AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
                ev.contentChangeTypes = AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE
                ev.setSource(host)
                it.requestSendAccessibilityEvent(host, ev)
            }
    }

    private var lastSignature = 0

    /** What the items say now, in one number: labels, states. */
    private fun signature(): Int {
        var h = items.count()
        for (i in 0 until items.count()) {
            if (!items.present(i)) continue
            h = h * 31 + items.label(i).hashCode()
            h = h * 31 + (if (items.enabled(i)) 1 else 0) + (if (items.selected(i)) 2 else 0)
        }
        return h
    }

    private fun at(x: Int, y: Int): Int {
        for (i in 0 until items.count()) {
            if (!items.present(i)) continue
            items.bounds(i, r)
            if (r.contains(x, y)) return i
        }
        return NONE
    }

    private fun send(id: Int, type: Int) {
        val am = host.context.getSystemService(AccessibilityManager::class.java) ?: return
        if (!am.isEnabled) return
        val parent = host.parent ?: return
        val ev = AccessibilityEvent(type)
        ev.packageName = host.context.packageName
        ev.className = "android.widget.Button"
        ev.setSource(host, id)
        if (id in 0 until items.count()) {
            ev.contentDescription = items.label(id)
            ev.isEnabled = items.enabled(id)
        }
        parent.requestSendAccessibilityEvent(host, ev)
    }

    /** Test hook: the click TalkBack makes on the first item whose label starts with [prefix]. */
    fun clickForTest(prefix: String, suffix: String = ""): String? {
        for (i in 0 until items.count()) {
            if (items.present(i) && items.label(i).startsWith(prefix) && items.label(i).endsWith(suffix)) {
                val label = items.label(i)
                return if (performAction(i, AccessibilityNodeInfo.ACTION_CLICK, null)) label else null
            }
        }
        return null
    }

    companion object {
        private const val NONE = Int.MIN_VALUE

        /** The ids of the items that get a node (#257): pure, unit-tested. */
        fun presentIds(count: Int, present: (Int) -> Boolean): List<Int> = (0 until count).filter(present)
    }
}

/** What a drawn bar does when the finger lifts (#245): act on the item the finger went down on,
 *  only if it lifts inside the bar on that same item; a slide to another item or off the bar, or
 *  a cancelled gesture, does nothing. Pure; unit-tested. */
object BarTouch {
    const val NONE = -1

    fun itemOnLift(downItem: Int, upItem: Int, inside: Boolean): Int =
            if (inside && downItem != NONE && downItem == upItem) downItem else NONE
}
