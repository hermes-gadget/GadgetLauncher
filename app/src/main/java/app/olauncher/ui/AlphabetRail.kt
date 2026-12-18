package app.olauncher.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.util.AttributeSet
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import app.olauncher.R
import app.olauncher.helper.getColorFromAttr

/** A scrubber for the existing list, never an app launcher in its own right. */
class AlphabetRail @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : View(context, attrs) {
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val marker = Paint(Paint.ANTI_ALIAS_FLAG)
    private val foreground = context.getColorFromAttr(R.attr.primaryColor)
    private var sections = emptyList<Char>()
    private var selected: Char? = null
    private var pointer = MotionEvent.INVALID_POINTER_ID
    private var chooser: AlertDialog? = null
    var haptics = true
    var jumpTo: (Char) -> Unit = {}

    init {
        isClickable = true
        isFocusable = true
        contentDescription = context.getString(R.string.alphabet_jump)
    }

    fun setSections(available: Set<Char>) {
        val next = AlphabetIndex.SECTIONS.filter { it in available }.toList()
        if (next == sections) return
        sections = next
        selected = null
        chooser?.dismiss()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (sections.isEmpty()) return
        val row = height.toFloat() / sections.size
        val density = resources.displayMetrics.density
        val scaledDensity = resources.displayMetrics.scaledDensity
        val x = width / 2f
        sections.forEachIndexed { i, letter ->
            val center = row * (i + .5f)
            val active = selected == letter
            if (active) {
                marker.color = ColorUtils.setAlphaComponent(foreground, 42)
                canvas.drawRoundRect(x - 16 * density, center - row / 2,
                    x + 16 * density, center + row / 2, 8 * density, 8 * density, marker)
            }
            label.textSize = minOf(row * .78f, (if (active) 17 else 13) * scaledDensity)
            label.color = if (active) foreground else ColorUtils.setAlphaComponent(foreground, 185)
            canvas.drawText(letter.toString(), x, center - (label.ascent() + label.descent()) / 2, label)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (sections.isEmpty()) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointer = event.getPointerId(0)
                parent.requestDisallowInterceptTouchEvent(true)
                scrub(event.y)
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(pointer)
                if (index >= 0) scrub(event.getY(index))
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == pointer) endScrub()
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> endScrub()
        }
        return true
    }

    private fun endScrub() {
        pointer = MotionEvent.INVALID_POINTER_ID
        selected = null
        parent.requestDisallowInterceptTouchEvent(false)
        invalidate()
    }

    private fun scrub(y: Float) {
        val letter = AlphabetIndex.at(y, height, sections) ?: return
        if (selected == letter) return
        selected = letter
        jumpTo(letter)
        if (haptics) performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        invalidate()
    }

    // Keyboard/DPAD and accessibility click have a full-size alternative to scrubbing.
    override fun performClick(): Boolean {
        if (sections.isEmpty()) return super.performClick()
        super.performClick()
        val choices = sections.toList()
        chooser?.dismiss()
        chooser = AlertDialog.Builder(context)
            .setTitle(R.string.alphabet_jump)
            .setItems(choices.map(Char::toString).toTypedArray()) { _, which ->
                jumpTo(choices[which])
            }
            .show()
        return true
    }

    override fun onDetachedFromWindow() {
        chooser?.dismiss()
        chooser = null
        super.onDetachedFromWindow()
    }
}
