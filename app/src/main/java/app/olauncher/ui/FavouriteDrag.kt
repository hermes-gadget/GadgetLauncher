package app.olauncher.ui

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.widget.TextView
import app.olauncher.data.Prefs
import app.olauncher.databinding.FragmentHomeBinding
import app.olauncher.helper.isEinkDisplay
import app.olauncher.helper.isSystemAnimationsDisabled
import kotlin.math.abs
import kotlin.math.roundToInt

/** The layout stays in slot order. Only the presentation moves until the user drops the row. */
internal class FavouriteDrag(
    private val home: FragmentHomeBinding,
    private val slots: List<TextView>,
    private val prefs: Prefs,
    private val drop: (from: Int, to: Int) -> Unit
) {
    private val scroll = home.homeScroll
    private val ctx = scroll.context
    private val slop = ViewConfiguration.get(ctx).scaledTouchSlop
    private val edge = ctx.px(64)
    private val origin = IntArray(2)
    private var rows = emptyList<TextView>()
    private var source = -1
    private var destination = -1
    private var startY = 0f
    private var finger = 0f
    private var startScroll = 0
    private var moving = false
    private var animate = true
    private var previousFrame = 0L
    val active get() = source >= 0

    fun begin(slot: Int, event: MotionEvent): Boolean {
        if (active || !prefs.hasFavourite(slot)) return false
        rows = slots.filterIndexed { i, _ -> prefs.hasFavourite(i + 1) }
        if (rows.size < 2) return false
        source = rows.indexOf(slots[slot - 1])
        destination = source
        startY = event.rawY
        finger = startY
        startScroll = scroll.scrollY
        scroll.getLocationOnScreen(origin)
        animate = !ctx.isEinkDisplay() && !ctx.isSystemAnimationsDisabled()
        home.mainLayout.motion?.interrupt()
        val selected = rows[source]
        selected.parent.requestDisallowInterceptTouchEvent(true)
        selected.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        selected.translationZ = ctx.px(4).toFloat()
        selected.setTextColor(ctx.highlight)
        return true
    }

    fun touch(event: MotionEvent) {
        if (!active) return
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                finger = event.rawY
                if (!moving && abs(finger - startY) <= slop) return
                moving = true
                position()
                scroll.removeCallbacks(advance)
                if (velocity() != 0f) {
                    previousFrame = SystemClock.uptimeMillis()
                    scroll.postOnAnimation(advance)
                }
            }
            MotionEvent.ACTION_UP -> {
                val row = rows[source]
                val from = slots.indexOf(row) + 1
                val to = slots.indexOf(rows[destination]) + 1
                val showMenu = !moving
                cancel()
                if (showMenu) row.performLongClick() else if (from != to) drop(from, to)
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> cancel()
        }
    }

    private fun velocity(): Float {
        val y = finger - origin[1]
        val depth = when {
            y < edge && scroll.canScrollVertically(-1) -> y - edge
            y > scroll.height - edge && scroll.canScrollVertically(1) -> y - scroll.height + edge
            else -> 0f
        }
        return (depth / edge).coerceIn(-1f, 1f) * ctx.px(760)
    }

    private val advance = object : Runnable {
        override fun run() {
            if (!active || !moving || !scroll.isAttachedToWindow) return
            val speed = velocity()
            if (speed == 0f) return
            val now = SystemClock.uptimeMillis()
            val amount = (speed * (now - previousFrame).coerceIn(1, 40) / 1000).roundToInt()
            previousFrame = now
            scroll.scrollBy(0, if (amount != 0) amount else if (speed > 0) 1 else -1)
            position()
            if (velocity() != 0f) scroll.postOnAnimation(this)
        }
    }

    private fun position() {
        val selected = rows[source]
        val travel = finger - startY + scroll.scrollY - startScroll
        selected.translationY = travel.coerceIn((rows.first().top - selected.top).toFloat(),
            (rows.last().bottom - selected.bottom).toFloat())
        val center = selected.top + selected.height / 2f + travel
        val next = rows.indices.count { i -> i != source && center >= rows[i].top + rows[i].height / 2f }
        if (next == destination) return
        destination = next
        selected.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        rows.forEachIndexed { i, row ->
            if (i == source) return@forEachIndexed
            val offset = when {
                i > source && i <= next -> -selected.height
                i < source && i >= next -> selected.height
                else -> 0
            }.toFloat()
            row.animate().cancel()
            if (animate) row.animate().translationY(offset).setDuration(115).start()
            else row.translationY = offset
        }
    }

    fun cancel() {
        if (!active) return
        scroll.removeCallbacks(advance)
        rows[source].apply {
            translationZ = 0f
            setTextColor(ctx.ink)
            parent?.requestDisallowInterceptTouchEvent(false)
        }
        rows.forEach { it.animate().cancel(); it.translationY = 0f }
        source = -1
        rows = emptyList()
        moving = false
    }
}
