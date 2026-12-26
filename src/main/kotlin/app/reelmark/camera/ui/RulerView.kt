package app.reelmark.camera.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.Bundle
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.OverScroller
import app.reelmark.camera.Theme
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** A tick ruler: the value under the centre marker is the selection. Drag or fling it; it snaps
 *  to the nearest tick. Ticks outside [lo, hi] (the current lens's limits) are dimmed and the
 *  ruler won't settle on them. Only "major" ticks show their label; the bubble shows the value.
 *
 *  Horizontal (portrait): values grow to the right. Vertical (landscape, along the picture's
 *  right edge): values grow upwards, labels to the left of the ticks.
 */
class RulerView(c: Context) : View(c) {
    fun interface Listener {
        /** [settled] is true when the ruler stopped moving. */
        fun onRulerChanged(ruler: RulerView, index: Int, settled: Boolean)
    }

    private var labels = emptyArray<String>()
    private var major = BooleanArray(0)
    private var lo = 0                   // selectable index range
    private var hi = 0
    private var offset = 0f              // px: index * spacing
    private var lastReported = -1
    private var listener: Listener? = null
    private var enabledRuler = true
    private var vertical = false

    private var spacing = Theme.dp(13f)
    private val tick = Theme.stroke(Theme.TEXT_DIM, 1.2f)
    private val tickOff = Theme.stroke(Theme.TEXT_OFF, 1.2f)
    private val marker = Theme.stroke(Theme.ACCENT, 2.2f)
    private val label = Theme.text(11.5f, Theme.TEXT, Theme.BOLD)
    private val labelOff = Theme.text(11.5f, Theme.TEXT_OFF, Theme.BOLD)
    private val bubbleText = Theme.text(19f, Theme.TEXT, Theme.BOLD).apply { textAlign = Paint.Align.CENTER }
    private val bubbleFill = Theme.fill(Theme.PANEL)
    private val bubbleLine = Theme.stroke(Theme.LINE, 1f)
    private val rect = RectF()

    private val scroller = OverScroller(c)
    private val touchSlop = ViewConfiguration.get(c).scaledTouchSlop
    private var velocity: VelocityTracker? = null
    private var downPos = 0f
    private var downOffset = 0f
    private var dragging = false
    /** The finger went down on a ruler still moving (fling, glide) and stopped it. */
    private var stoppedMotion = false

    fun setListener(l: Listener?) {
        listener = l
    }

    /** What the ruler sets, for TalkBack ("ISO", "Shutter", ...): read with the value (#242). */
    var accessibilityName = ""
        set(v) {
            field = v
            describe()
        }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun describe() {
        contentDescription = if (labels.isEmpty()) accessibilityName else (accessibilityName + " " + labels[index]).trim()
    }

    // TalkBack: a slider with its value; scrolling forward or backward moves one tick and reports
    // it as a settled change, as a tap at the side does (#242)
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.SeekBar"
        if (labels.isEmpty()) return
        info.rangeInfo = AccessibilityNodeInfo.RangeInfo(AccessibilityNodeInfo.RangeInfo.RANGE_TYPE_INT, lo.toFloat(), hi.toFloat(), index.toFloat())
        info.isScrollable = enabledRuler
        info.isEnabled = enabledRuler
        if (enabledRuler && index < hi) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
        if (enabledRuler && index > lo) info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
    }

    override fun performAccessibilityAction(action: Int, arguments: Bundle?): Boolean {
        val step = when (action) {
            AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> 1
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> -1
            else -> return super.performAccessibilityAction(action, arguments)
        }
        return stepForAccessibility(step)
    }

    /** One tick forward (+1) or back (-1), reported as settled; false at the end or disabled. */
    fun stepForAccessibility(step: Int): Boolean {
        if (!enabledRuler || labels.isEmpty() || stepWithin(index, step, lo, hi) == 0) return false
        scroller.forceFinished(true)
        offset = clampIndex(index + step) * spacing
        report(true)
        invalidate()
        sendAccessibilityEvent(AccessibilityEvent.TYPE_VIEW_SELECTED)
        return true
    }

    fun setVertical(v: Boolean) {
        if (vertical != v) {
            vertical = v
            if (labels.isNotEmpty())
                setItems(labels, major, lo, hi, index)
        }
    }

    /** New set of ticks; [lo]..[hi] is the selectable range. */
    fun setItems(labels: Array<String>, major: BooleanArray, lo: Int, hi: Int, index: Int) {
        this.labels = labels
        this.major = major
        // ticks far enough apart that labelled ticks don't crowd: short lists get wide spacing,
        // long lists (white balance, tint) keep fine ticks and label only some of them
        val majors = labels.indices.filter { major[it] }
        val widest = majors.maxOfOrNull { label.measureText(labels[it]) } ?: 0f
        val perMajor = labels.size / maxOf(1, majors.size).toFloat()
        val need = if (vertical) label.textSize * 1.6f else widest + Theme.dp(14f)
        spacing = maxOf(Theme.dp(if (vertical) 9f else 13f), minOf(Theme.dp(70f), need / perMajor))
        this.lo = lo.coerceIn(0, maxOf(0, labels.size - 1))
        this.hi = hi.coerceIn(this.lo, maxOf(this.lo, labels.size - 1))
        scroller.forceFinished(true)
        offset = clampIndex(index) * spacing
        lastReported = clampIndex(index)
        invalidate()
        describe()
    }

    fun setIndex(i: Int) {
        if (dragging || !scroller.isFinished)
            return
        offset = clampIndex(i) * spacing
        lastReported = clampIndex(i)
        invalidate()
        describe()
    }

    val index: Int get() = clampIndex((offset / spacing).roundToInt())

    fun count() = labels.size

    fun setRulerEnabled(e: Boolean) {
        enabledRuler = e
        invalidate()
    }

    private fun clampIndex(i: Int) = maxOf(lo, minOf(hi, i))

    override fun onDraw(c: Canvas) {
        if (labels.isEmpty())
            return
        if (vertical) drawVertical(c) else drawHorizontal(c)
    }

    private fun drawHorizontal(c: Canvas) {
        val w = width
        val h = height
        val cx = w / 2f
        val tickTop = h * 0.56f
        val tickBottom = h * 0.86f
        val first = floor((offset - cx) / spacing).toInt() - 1
        val last = ceil((offset + cx) / spacing).toInt() + 1
        // the value bubble covers the middle; labels stay clear of it and of each other
        val v = labels[index]
        val bubbleW = maxOf(bubbleText.measureText(v) + Theme.dp(22f), Theme.dp(64f))
        val bubbleHalf = bubbleW / 2 + Theme.dp(4f)
        var lastRight = -Float.MAX_VALUE
        label.textAlign = Paint.Align.CENTER
        labelOff.textAlign = Paint.Align.CENTER
        for (i in maxOf(0, first)..minOf(labels.size - 1, last)) {
            val x = cx + i * spacing - offset
            val on = enabledRuler && i in lo..hi
            val big = major[i]
            c.drawLine(x, if (big) tickTop else tickTop + (tickBottom - tickTop) * 0.45f, x, tickBottom, if (on) tick else tickOff)
            if (big) {
                val half = label.measureText(labels[i]) / 2
                val clearOfBubble = x + half < cx - bubbleHalf || x - half > cx + bubbleHalf
                if (clearOfBubble && x - half > lastRight + Theme.dp(6f)) {
                    c.drawText(labels[i], x, tickTop - Theme.dp(6f), if (on) label else labelOff)
                    lastRight = x + half
                }
            }
        }
        c.drawLine(cx, tickTop - Theme.dp(2f), cx, h - Theme.dp(2f), marker)
        rect.set(cx - bubbleW / 2, Theme.dp(2f), cx + bubbleW / 2, tickTop - Theme.dp(4f))
        drawBubble(c, v)
    }

    private fun drawVertical(c: Canvas) {
        val w = width
        val h = height
        val cy = h / 2f
        val tickRight = w - Theme.dp(4f)
        val bigLen = minOf(Theme.dp(22f), w * 0.3f)
        val smallLen = bigLen * 0.5f
        val first = floor((offset - cy) / spacing).toInt() - 1
        val last = ceil((offset + cy) / spacing).toInt() + 1
        val v = labels[index]
        val bubbleH = bubbleText.textSize * 1.7f
        var lastTop = Float.MAX_VALUE
        label.textAlign = Paint.Align.RIGHT
        labelOff.textAlign = Paint.Align.RIGHT
        val fm = label.fontMetrics
        val th = fm.descent - fm.ascent
        for (i in maxOf(0, first)..minOf(labels.size - 1, last)) {
            val y = cy - (i * spacing - offset)
            val on = enabledRuler && i in lo..hi
            val big = major[i]
            c.drawLine(tickRight - if (big) bigLen else smallLen, y, tickRight, y, if (on) tick else tickOff)
            if (big && abs(y - cy) > bubbleH / 2 + th / 2 && y + th / 2 < lastTop - Theme.dp(3f)) {
                c.drawText(labels[i], tickRight - bigLen - Theme.dp(5f), y - (fm.ascent + fm.descent) / 2, if (on) label else labelOff)
                lastTop = y - th / 2
            }
        }
        val tw = maxOf(bubbleText.measureText(v) + Theme.dp(18f), Theme.dp(56f))
        rect.set(Theme.dp(2f), cy - bubbleH / 2, Theme.dp(2f) + tw, cy + bubbleH / 2)
        // the value line from the box's edge, not from under it (1.4.3, #559: its round end showed 2 px left of the box)
        c.drawLine(rect.right, cy, tickRight, cy, marker)
        drawBubble(c, v)
    }

    private fun drawBubble(c: Canvas, v: String) {
        c.drawRoundRect(rect, Theme.dp(6f), Theme.dp(6f), bubbleFill)
        c.drawRoundRect(rect, Theme.dp(6f), Theme.dp(6f), bubbleLine)
        val fm = bubbleText.fontMetrics
        c.drawText(v, rect.centerX(), rect.centerY() - (fm.ascent + fm.descent) / 2, if (enabledRuler) bubbleText else labelOff)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (!enabledRuler || labels.isEmpty())
            return false
        val vt = velocity ?: VelocityTracker.obtain().also { velocity = it }
        vt.addMovement(e)
        val pos = if (vertical) e.y else e.x
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // a tap that stops a fling or glide must settle it (#81); a tap on a ruler at
                // rest changes nothing (#110)
                stoppedMotion = !scroller.isFinished || abs(offset - index * spacing) > 0.5f
                scroller.forceFinished(true)
                downPos = pos
                downOffset = offset
                dragging = false
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_MOVE -> {
                val d = pos - downPos
                if (!dragging && abs(d) > touchSlop)
                    dragging = true
                if (dragging) {
                    // horizontal: content follows the finger (drag left = higher values);
                    // vertical: drag down brings the higher values (above) to the centre
                    offset = (if (vertical) downOffset + d else downOffset - d).coerceIn(lo * spacing, hi * spacing)
                    report(false)
                    invalidate()
                }
            }
            MotionEvent.ACTION_CANCEL -> {
                // the gesture was taken away (back gesture, panel closing): no step; settle on the
                // nearest tick only if the ruler was dragged or stopped moving (#64, #147)
                if (cancelAction(dragging, stoppedMotion) == TAP_SETTLE)
                    animateTo((offset / spacing).roundToInt())
                endGesture()
            }
            MotionEvent.ACTION_UP -> {
                if (!dragging) {
                    // a tap away from the centre steps one tick that way
                    val mid = (if (vertical) height else width) / 2f
                    var step = if (pos < mid - Theme.dp(30f)) -1 else if (pos > mid + Theme.dp(30f)) 1 else 0
                    if (vertical)
                        step = -step   // above the centre = higher
                    // a tap at the centre that stopped a fling settles on the nearest tick and
                    // reports it, so settle-only settings apply and the panel stops "dragging"
                    // (#81); a tap at the centre of a ruler at rest reports nothing, so an auto
                    // setting (white balance, exposure, focus) stays auto (#110); a side tap the
                    // ruler's end swallows is no step (#147)
                    when (val act = tapAction(stepWithin(index, step, lo, hi), stoppedMotion)) {
                        TAP_SETTLE -> animateTo((offset / spacing).roundToInt())
                        TAP_NOTHING -> {}
                        else -> animateTo(index + act)
                    }
                } else {
                    vt.computeCurrentVelocity(1000)
                    val v = if (vertical) vt.yVelocity else -vt.xVelocity
                    if (abs(v) > ViewConfiguration.get(context).scaledMinimumFlingVelocity)
                        flingTo(v)
                    else
                        animateTo((offset / spacing).roundToInt())
                }
                endGesture()
            }
        }
        return true
    }

    private fun endGesture() {
        dragging = false
        velocity?.recycle()
        velocity = null
    }

    /** Fling, but land exactly on a tick: work out where a free fling would stop, snap that to
     *  the nearest selectable tick, and glide there. [v]: offset change per second. */
    private fun flingTo(v: Float) {
        scroller.fling(offset.toInt(), 0, v.toInt(), 0, (lo * spacing).toInt(), (hi * spacing).toInt(), 0, 0)
        val end = scroller.finalX
        scroller.forceFinished(true)
        val target = (clampIndex((end / spacing).roundToInt()) * spacing).toInt()
        val duration = minOf(650f, 180 + abs(v) / 12).toInt()
        scroller.startScroll(offset.toInt(), 0, target - offset.toInt(), 0, duration)
        postInvalidateOnAnimation()
    }

    private fun animateTo(i: Int) {
        val target = (clampIndex(i) * spacing).toInt()
        scroller.startScroll(offset.toInt(), 0, target - offset.toInt(), 0, 160)
        postInvalidateOnAnimation()
    }

    override fun computeScroll() {
        if (scroller.computeScrollOffset()) {
            offset = scroller.currX.toFloat()
            report(false)
            postInvalidateOnAnimation()
            if (scroller.isFinished) {
                offset = clampIndex((offset / spacing).roundToInt()) * spacing
                report(true)
            }
        } else if (!dragging && lastReported >= 0 && abs(offset - index * spacing) > 0.5f) {
            offset = index * spacing
            report(true)   // a snap is a settle too (#81)
            invalidate()
        }
    }

    private fun report(settled: Boolean) {
        val idx = index
        if (idx != lastReported || settled) {
            lastReported = idx
            describe()
            listener?.onRulerChanged(this, idx, settled)
        }
    }

    companion object {
        /** What a tap (no drag) does (#81, #110): [TAP_NOTHING], [TAP_SETTLE] (settle on the
         *  nearest tick and report it), or a step of +1 / -1 tick. Plain Kotlin, unit-tested. */
        const val TAP_NOTHING = Int.MIN_VALUE
        const val TAP_SETTLE = 0

        fun tapAction(step: Int, stoppedMotion: Boolean): Int = when {
            step != 0 -> step
            stoppedMotion -> TAP_SETTLE
            else -> TAP_NOTHING
        }

        /** What a cancelled gesture does (#64, #147): settle on the nearest tick only if the
         *  finger dragged the ruler or stopped it moving; a cancel on a ruler at rest (e.g. a back
         *  swipe across it) changes nothing, so an auto setting stays auto. */
        fun cancelAction(dragging: Boolean, stoppedMotion: Boolean) = if (dragging || stoppedMotion) TAP_SETTLE else TAP_NOTHING

        /** A step that the ends of the ruler swallow (a side tap at the first or last tick) is
         *  no step at all (#147). */
        fun stepWithin(index: Int, step: Int, lo: Int, hi: Int) = (index + step).coerceIn(lo, maxOf(lo, hi)) - index
    }
}
