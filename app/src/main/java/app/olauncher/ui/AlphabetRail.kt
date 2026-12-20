package app.olauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import app.olauncher.data.AppModel
import app.olauncher.R
import kotlin.math.abs
import kotlin.math.min

internal const val HOME_MARK = "☆"

internal fun section(label: String): String {
    val trimmed = label.trimStart()
    if (trimmed.isEmpty()) return ""
    val first = trimmed.codePointAt(0)
    return if (Character.isLetter(first)) String(Character.toChars(Character.toUpperCase(first))) else "#"
}

internal fun List<AppModel>.sections() = map { section(it.appLabel) }.filter { it.isNotBlank() }.distinct()

internal fun indexAt(y: Float, height: Float, count: Int): Int =
    if (height <= 0 || count <= 0) -1 else (y * count / height).toInt().coerceIn(0, count - 1)

/** The same rail receives the entire pointer stream, even when the drawer opens underneath. */
class AlphabetRail(context: Context, attrs: AttributeSet) : View(context, attrs) {
    init {
        contentDescription = context.getString(R.string.browse_apps)
        isFocusable = true
        isClickable = true
    }

    override fun performClick(): Boolean {
        super.performClick()
        val target = letters.getOrNull(selected) ?: letters.firstOrNull { it != HOME_MARK }
        if (target != null) jump(target, true)
        return true
    }

    private val dp = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    var letters = emptyList<String>()
        set(value) {
            if (value == field) return
            val pressed = field.getOrNull(selected)
            field = value
            if (pressed != null && value.isNotEmpty()) {
                // Installation or renaming can change the index while the thumb is down.
                selected = value.indexOf(pressed).takeIf { it >= 0 }
                    ?: indexAt(thumbY - topInset, step * value.size, value.size)
            } else {
                reset()
            }
            invalidate()
        }
    var quietAtRest = false
        set(value) {
            field = value
            invalidate()
        }
    var ink = -1
    var accent = -1
    var jump: (String, Boolean) -> Unit = { _, _ -> }
    var doubleTap: (() -> Unit)? = null
    var cancelled: () -> Unit = {}
    private var selected = -1
    internal val isTrackingTouch get() = selected >= 0
    private var downY = 0f
    private var thumbX = 0f
    private var thumbY = 0f
    private var dragging = false
    private var lastTapY = 0f
    private var pending: String? = null
    private val tap = Runnable {
        val label = pending
        pending = null
        if (label != null && isShown && label in letters) jump(label, true)
    }
    private val step get() = min(27 * dp, height.toFloat() / letters.size.coerceAtLeast(1))
    private val topInset get() = (height - step * letters.size) / 2

    override fun onDraw(canvas: Canvas) {
        if (height < 44 * dp || quietAtRest && selected < 0) return
        val x = width - 26 * dp
        // Thin the painted marks on short displays without losing touch destinations.
        val stride = kotlin.math.ceil(12 * dp / step).toInt().coerceAtLeast(1)
        val bend = ((width - thumbX) / dp * .65f + 68).coerceIn(58f, 106f) * dp
        val radius = min(height * .48f, 167 * dp).coerceAtLeast(48 * dp)
        letters.forEachIndexed { i, letter ->
            if (selected != i && i % stride != 0) return@forEachIndexed
            val y = topInset + (i + .5f) * step
            val distance = (abs(y - thumbY) / radius).coerceAtMost(1f)
            // A smooth wave which follows the finger between two letter stops.
            val weight = if (selected < 0) 0f else 1f - distance * distance * (3f - 2f * distance)
            val centre = x - weight * bend
            paint.color = if (i == selected) accent else ink
            paint.alpha = if (selected >= 0) 255 else 195
            paint.textSize = min(step * stride * .8f, (if (letter == HOME_MARK) 17f else 12f + 3f * weight) * dp)
            canvas.drawText(letter, centre, y - (paint.ascent() + paint.descent()) / 2, paint)
        }
        if (selected !in letters.indices) return
        val circleX = (x - bend - 36 * dp).coerceAtLeast(22 * dp)
        val centre = thumbY.coerceIn(22 * dp, height - 22 * dp)
        paint.color = accent
        canvas.drawCircle(circleX, centre, 21 * dp, paint)
        paint.textSize = 25 * dp
        paint.color = 0xff102025.toInt()
        canvas.drawText(letters[selected], circleX, centre - (paint.ascent() + paint.descent()) / 2, paint)
    }

    fun reset() {
        removeCallbacks(tap)
        pending = null
        selected = -1
        dragging = false
        invalidate()
    }

    override fun onDetachedFromWindow() {
        reset()
        super.onDetachedFromWindow()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (letters.isEmpty() || height < 44 * dp) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (event.x < width - 48 * dp || !quietAtRest && event.y !in topInset..(height - topInset)) return false
                downY = event.y
                dragging = false
                if (pending != null && abs(lastTapY - downY) < 36 * dp) {
                    reset()
                    doubleTap?.invoke()
                    return true
                }
                reset()
            }
            MotionEvent.ACTION_CANCEL -> {
                reset()
                cancelled()
                return true
            }
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> if (selected == -1) return true
            else -> return true
        }
        thumbX = event.x
        thumbY = event.y.coerceIn(topInset, height - topInset)
        val i = indexAt(thumbY - topInset, step * letters.size, letters.size)
        val moved = i != selected
        if (moved) {
            selected = i
            performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
        val end = event.actionMasked == MotionEvent.ACTION_UP
        if (!dragging && abs(event.y - downY) > slop) {
            dragging = true
            jump(letters[i], false)
        } else if (dragging && moved) jump(letters[i], false)
        if (end) {
            if (dragging) jump(letters[i], true)
            else if (doubleTap == null) performClick()
            else {
                pending = letters[i]
                lastTapY = event.y
                postDelayed(tap, ViewConfiguration.getDoubleTapTimeout().toLong())
            }
            selected = -1
            dragging = false
        }
        invalidate()
        return true
    }
}
